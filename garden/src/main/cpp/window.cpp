// Dolphin's picture on a computer, for desktop.Screen. The window belongs to the app's own thread, which draws its menus over
// everything. So Dolphin draws into textures, with a context of its own that shares them, and hands over each finished one.

#include <jni.h>

#include <algorithm>
#include <array>
#include <atomic>
#include <chrono>
#include <condition_variable>
#include <cstdio>
#include <exception>
#include <memory>
#include <mutex>
#include <string>

#include "Common/GL/GLContext.h"
#include "VideoCommon/Present.h"

#include <GLES3/gl3.h>
#ifdef _WIN32
#include <windows.h>
#endif

namespace
{
// Those of GLFW, which has made the contexts, one for each of its hidden windows. The first is for Dolphin's own thread,
// the others are for those that prepare shaders: three before the start, or one later on, and three of its resource packs.
void* (*s_find)(const char*) = nullptr;
void (*s_make_current)(void*) = nullptr;
std::array<void*, 8> s_windows{};
std::array<std::atomic<bool>, 8> s_taken{};
std::mutex s_open_lock;
std::condition_variable s_opened;
bool s_open = false;
std::atomic<int> s_width{1280}, s_height{720};

struct Picture
{
  GLuint texture = 0;
  int width = 0, height = 0;
  GLsync ready = nullptr;  // Dolphin has drawn it
  GLsync free = nullptr;   // the window has drawn with it
};
std::mutex s_lock;
std::array<Picture, 4> s_pictures;  // under s_lock, but the one at s_drawn is Dolphin's alone and the one at s_seen the window's
int s_drawn = 0, s_newest = -1, s_seen = -1;

class WindowContext final : public GLContext
{
public:
  explicit WindowContext(void* window, bool shared) : m_window(window) { m_is_shared = shared; }
  ~WindowContext() override
  {
    ClearCurrent();
    // Dolphin ends the threads that prepare shaders and starts others, when it is done with the first ones.
    if (m_is_shared)
      s_taken[std::find(s_windows.begin(), s_windows.end(), m_window) - s_windows.begin()] = false;
  }
  bool IsHeadless() const override { return false; }
  std::unique_ptr<GLContext> CreateSharedContext() override
  {
    size_t at = 1;
    while (at < s_windows.size() && s_taken[at].exchange(true))
      ++at;
    if (at == s_windows.size())
      return nullptr;
    auto context = std::make_unique<WindowContext>(s_windows[at], true);
    context->m_opengl_mode = Mode::OpenGL;
    return context;
  }
  bool MakeCurrent() override
  {
    s_make_current(m_window);
    return true;
  }
  bool ClearCurrent() override
  {
    if (s_make_current)
      s_make_current(nullptr);
    return true;
  }
  void* GetFuncAddress(const std::string& name) override { return s_find(name.c_str()); }
  unsigned GetFramebuffer() const override { return m_framebuffer; }
  void Update() override
  {
    m_backbuffer_width = s_width;
    m_backbuffer_height = s_height;
    Attach();
  }
  void Swap() override
  {
    GLsync ready = glFenceSync(GL_SYNC_GPU_COMMANDS_COMPLETE, 0);
    glFlush();
    {
      std::lock_guard guard(s_lock);
      std::swap(s_pictures[s_drawn].ready, ready);
      s_newest = s_drawn;
      for (int i = 0; i < static_cast<int>(s_pictures.size()); ++i)
        if (i != s_newest && i != s_seen)
          s_drawn = i;
    }
    if (ready)
      glDeleteSync(ready);
    Attach();
  }

protected:
  bool Initialize(const WindowSystemInfo&, bool, bool) override
  {
    if (!m_window || !s_find)
      return false;
    m_opengl_mode = Mode::OpenGL;
    MakeCurrent();
    glGenFramebuffers(1, &m_framebuffer);
    Update();
    return true;
  }

private:
  // Makes the next free texture the one that Dolphin draws into, as large as its place in the window.
  void Attach()
  {
    Picture& p = s_pictures[s_drawn];
    GLsync free = nullptr;
    {
      std::lock_guard guard(s_lock);
      std::swap(p.free, free);
    }
    if (free)
    {
      glWaitSync(free, 0, GL_TIMEOUT_IGNORED);
      glDeleteSync(free);
    }
    const int width = std::max<int>(m_backbuffer_width, 1), height = std::max<int>(m_backbuffer_height, 1);
    // Dolphin remembers what it has bound, so everything goes back to how it was.
    GLint bound_texture, bound_framebuffer, unit;
    glGetIntegerv(GL_ACTIVE_TEXTURE, &unit);
    glActiveTexture(GL_TEXTURE0);
    glGetIntegerv(GL_TEXTURE_BINDING_2D, &bound_texture);
    glGetIntegerv(GL_DRAW_FRAMEBUFFER_BINDING, &bound_framebuffer);
    if (!p.texture || p.width != width || p.height != height)
    {
      if (!p.texture)
        glGenTextures(1, &p.texture);
      glBindTexture(GL_TEXTURE_2D, p.texture);
      glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, width, height, 0, GL_RGBA, GL_UNSIGNED_BYTE, nullptr);
      glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
      glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
      glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
      glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
      p.width = width;
      p.height = height;
      glBindTexture(GL_TEXTURE_2D, bound_texture);
    }
    glBindFramebuffer(GL_DRAW_FRAMEBUFFER, m_framebuffer);
    glFramebufferTexture2D(GL_DRAW_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, p.texture, 0);
    glBindFramebuffer(GL_DRAW_FRAMEBUFFER, bound_framebuffer);
    glActiveTexture(unit);
  }

  void* m_window;
  GLuint m_framebuffer = 0;
};

// Notes in the log where the garden gave up. The numbers are places in garden.dll.
[[noreturn]] void GaveUp()
{
  std::fputs("The garden gave up at", stderr);
#ifdef _WIN32
  HMODULE self = nullptr;
  GetModuleHandleExW(GET_MODULE_HANDLE_EX_FLAG_FROM_ADDRESS | GET_MODULE_HANDLE_EX_FLAG_UNCHANGED_REFCOUNT, reinterpret_cast<LPCWSTR>(&GaveUp), &self);
  void* frames[24];
  const int n = CaptureStackBackTrace(1, 24, frames, nullptr);
  for (int i = 0; i < n; ++i)
    std::fprintf(stderr, " %llx", static_cast<unsigned long long>(static_cast<char*>(frames[i]) - reinterpret_cast<char*>(self)));
  std::fputs("\n", stderr);
#endif
  std::fflush(stderr);
  std::abort();
}
[[maybe_unused]] const auto s_gave_up = std::set_terminate(GaveUp);
}  // namespace

// What windows.patch asks for in GLContext.cpp, in place of a context for a real window.
std::unique_ptr<GLContext> EmeraldGarden_CreateContext()
{
  // Dolphin may be ready before the window has painted for the first time.
  std::unique_lock guard(s_open_lock);
  s_opened.wait_for(guard, std::chrono::seconds(60), [] { return s_open; });
  return std::make_unique<WindowContext>(s_windows[0], false);
}

extern "C" {

JNIEXPORT void JNICALL Java_desktop_Screen_gardenOpen(JNIEnv* env, jclass, jlong find, jlong make_current, jlongArray windows)
{
  std::lock_guard guard(s_open_lock);
  std::array<jlong, 8> all{};
  env->GetLongArrayRegion(windows, 0, all.size(), all.data());
  for (size_t i = 0; i < all.size(); ++i)
    s_windows[i] = reinterpret_cast<void*>(all[i]);
  s_make_current = reinterpret_cast<void (*)(void*)>(make_current);
  s_find = reinterpret_cast<void* (*)(const char*)>(find);
  eg_gl_open(s_find);
  s_open = true;
  s_opened.notify_all();
}

JNIEXPORT void JNICALL Java_desktop_Screen_gardenSize(JNIEnv*, jclass, jint width, jint height)
{
  if (s_width == width && s_height == height)
    return;
  s_width = width;
  s_height = height;
  if (g_presenter)
    g_presenter->ResizeSurface();
}

// The newest picture's texture, 0 before the first one. It stays the window's until the next call.
JNIEXPORT jint JNICALL Java_desktop_Screen_garden(JNIEnv* env, jclass, jintArray size)
{
  GLsync ready = nullptr;
  {
    std::lock_guard guard(s_lock);
    if (s_newest >= 0 && s_newest != s_seen)
    {
      if (s_seen >= 0)
      {
        s_pictures[s_seen].free = glFenceSync(GL_SYNC_GPU_COMMANDS_COMPLETE, 0);
        // Without this the other context might wait for something that never set out.
        glFlush();
      }
      s_seen = s_newest;
      std::swap(s_pictures[s_seen].ready, ready);
    }
  }
  if (ready)
  {
    glWaitSync(ready, 0, GL_TIMEOUT_IGNORED);
    glDeleteSync(ready);
  }
  if (s_seen < 0)
    return 0;
  const Picture& p = s_pictures[s_seen];
  const jint values[2] = {p.width, p.height};
  env->SetIntArrayRegion(size, 0, 2, values);
  return static_cast<jint>(p.texture);
}
}
