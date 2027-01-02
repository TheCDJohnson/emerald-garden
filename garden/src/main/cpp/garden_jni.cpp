// Emerald Garden's front end to Dolphin's core libraries, for app.emeraldgarden.Dolphin.
// Adapted from PokeDaisy's wii module (pk_wii_jni.cpp) by Lidor Itzhari, GPLv3: GameCube pad instead of Wii Remote,
// the disc read through a file descriptor, sound through AAudio, and a hook that runs once per video field.
//
// Threads: run() is the host thread and blocks until stop(). onField() is called on the emulated CPU's thread, so the
// game stands still while it reads and writes memory. The rest may be called from any thread.

#include <jni.h>

#if defined(EG_DESKTOP) && !defined(_WIN32)
#include <unistd.h>
#endif

#include <aaudio/AAudio.h>
#include <android/bitmap.h>
#include <android/log.h>
#include <android/native_window_jni.h>

#include <algorithm>
#include <atomic>
#include <chrono>
#include <condition_variable>
#include <cstdlib>
#include <cstring>
#include <limits>
#include <functional>
#include <memory>
#include <mutex>
#include <utility>
#include <span>
#include <string>
#include <thread>

#include "AudioCommon/Mixer.h"
#include "AudioCommon/SoundStream.h"
#include "Common/CommonTypes.h"
#include "Common/Event.h"
#include "Common/FileUtil.h"
#include "Common/HookableEvent.h"
#include "Common/MsgHandler.h"
#include "Common/Swap.h"
#include "Common/WindowSystemInfo.h"
#include "Core/Boot/Boot.h"
#include "Core/BootManager.h"
#include "Core/Config/GraphicsSettings.h"
#include "Core/Config/MainSettings.h"
#include "Core/Core.h"
#include "Core/DolphinAnalytics.h"
#include "Core/FreeLookManager.h"
#include "Core/HW/EXI/EXI_Device.h"
#include "Core/HW/GBAPad.h"
#include "Core/HW/GCKeyboard.h"
#include "Core/HW/GCPad.h"
#include "Core/HW/Memmap.h"
#include "Core/HW/SI/SI_Device.h"
#include "Core/HW/Wiimote.h"
#include "Core/Host.h"
#include "Core/HotkeyManager.h"
#include "Core/State.h"
#include "Core/System.h"
#include "DiscIO/DiscUtils.h"
#include "DiscIO/Volume.h"
#include "InputCommon/ControllerInterface/ControllerInterface.h"
#include "InputCommon/ControllerInterface/Touch/InputOverrider.h"
#include "UICommon/UICommon.h"
#include "VideoCommon/EmeraldGarden.h"
#include "VideoCommon/PerformanceMetrics.h"
#include "VideoCommon/Present.h"
#include "VideoCommon/VideoEvents.h"
#include "VideoCommon/VideoConfig.h"

#include <mgba/core/core.h>

#include "tiny_garden.h"

#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, "emerald-garden", __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, "emerald-garden", __VA_ARGS__)

#ifndef EG_DESKTOP
extern "C" void EmeraldGarden_IDCacheSetJavaVM(JavaVM* vm);  // dolphin.patch
#endif

namespace
{
namespace Touch = ciface::Touch;

#ifdef EG_DESKTOP
std::string DISC;
#else
constexpr const char* DISC = "content://emerald-garden/disc";
#endif

JavaVM* s_vm = nullptr;
jclass s_class = nullptr;
jmethodID s_on_field = nullptr;
jmethodID s_on_alert = nullptr;

std::atomic<int> s_disc_fd{-1};
std::mutex s_surface_lock;
std::condition_variable s_surface_cv;
ANativeWindow* s_surface = nullptr;
Common::Event s_host_event;
std::atomic<bool> s_stop{false};
std::atomic<bool> s_booting{false};
std::atomic<bool> s_muted{false};
// What keepState and backState ask of the thread in run(), the only one that may do it.
std::mutex s_ask_lock;
std::string s_ask_path;
std::atomic<int> s_ask{0};
bool s_ask_worked = false;
Common::Event s_ask_done;
AAudioStream* s_audio = nullptr;
constexpr u32 SAMPLE_RATE = 48000;
// The loudest sample since speed() last asked, for the report.
std::atomic<int> s_peak{0};

Core::System& Sys() { return Core::System::GetInstance(); }

struct ThreadEnv
{
  JNIEnv* env = nullptr;
  bool attached = false;
  JNIEnv* Get()
  {
    if (!env && s_vm->GetEnv(reinterpret_cast<void**>(&env), JNI_VERSION_1_6) != JNI_OK)
#ifdef EG_DESKTOP
      attached = s_vm->AttachCurrentThreadAsDaemon(reinterpret_cast<void**>(&env), nullptr) == JNI_OK;
#else
      attached = s_vm->AttachCurrentThread(&env, nullptr) == JNI_OK;
#endif
    return env;
  }
  ~ThreadEnv()
  {
    if (attached)
      s_vm->DetachCurrentThread();
  }
};
thread_local ThreadEnv t_env;

bool OnAlert(const char* caption, const char* text, bool yes_no, Common::MsgType)
{
  LOGW("%s: %s", caption, text);
  if (JNIEnv* env = t_env.Get())
  {
    jstring j = env->NewStringUTF(text ? text : "");
    env->CallStaticVoidMethod(s_class, s_on_alert, j);
    env->ExceptionClear();
    env->DeleteLocalRef(j);
  }
  // Nobody is there to answer. Yes, but never "try again" for ever.
  static std::string last;
  static int repeats = 0;
  const std::string now = text ? text : "";
  repeats = now == last ? repeats + 1 : 0;
  last = now;
  return !(yes_no && (repeats >= 3 || now.find("another attempt") != std::string::npos));
}

void OnField()
{
  JNIEnv* env = t_env.Get();
  if (!env)
    return;
  env->CallStaticVoidMethod(s_class, s_on_field);
  if (env->ExceptionCheck())
  {
    env->ExceptionDescribe();
    env->ExceptionClear();
  }
}

std::string JString(JNIEnv* env, jstring s)
{
  const char* chars = env->GetStringUTFChars(s, nullptr);
  std::string out(chars);
  env->ReleaseStringUTFChars(s, chars);
  return out;
}

// The game's main memory at an address, or null when the whole range is not in it.
u8* Ram(u32 address, u32 size)
{
  auto& memory = Sys().GetMemory();
  const u32 at = address & 0x3FFFFFFF;
  if ((address >> 30) != 2 || at >= memory.GetRamSizeReal() || size > memory.GetRamSizeReal() - at)
    return nullptr;
  u8* ram = memory.GetRAM();
  return ram ? ram + at : nullptr;
}

aaudio_data_callback_result_t OnAudio(AAudioStream*, void*, void* data, int32_t frames)
{
  auto* out = static_cast<s16*>(data);
  auto* stream = Sys().GetSoundStream();
  size_t got = 0;
  if (stream && stream->GetMixer())
    got = stream->GetMixer()->Mix(out, frames);
  if (s_muted)
    got = 0;
  std::fill(out + got * 2, out + frames * 2, s16{0});
  int peak = s_peak.load();
  for (int32_t i = 0; i < frames * 2; i++)
    peak = std::max(peak, std::abs(static_cast<int>(out[i])));
  s_peak = peak;
  return AAUDIO_CALLBACK_RESULT_CONTINUE;
}

void StartAudio()
{
  auto* stream = Sys().GetSoundStream();
  AAudioStreamBuilder* builder = nullptr;
  if (!stream || !stream->GetMixer() || AAudio_createStreamBuilder(&builder) != AAUDIO_OK)
    return;
  // "No Audio Output" puts Dolphin's mixer at 0 Hz, and then it throws every sample away.
  stream->GetMixer()->SetSampleRate(SAMPLE_RATE);
  AAudioStreamBuilder_setFormat(builder, AAUDIO_FORMAT_PCM_I16);
  AAudioStreamBuilder_setChannelCount(builder, 2);
  AAudioStreamBuilder_setSampleRate(builder, static_cast<int32_t>(SAMPLE_RATE));
  AAudioStreamBuilder_setPerformanceMode(builder, AAUDIO_PERFORMANCE_MODE_LOW_LATENCY);
  AAudioStreamBuilder_setDataCallback(builder, OnAudio, nullptr);
  if (AAudioStreamBuilder_openStream(builder, &s_audio) == AAUDIO_OK)
  {
    AAudioStream_setBufferSizeInFrames(s_audio, AAudioStream_getFramesPerBurst(s_audio) * 3);
    AAudioStream_requestStart(s_audio);
  }
  else
  {
    s_audio = nullptr;
    LOGW("no sound output");
  }
  AAudioStreamBuilder_delete(builder);
}

void StopAudio()
{
  if (s_audio)
    AAudioStream_close(s_audio);
  s_audio = nullptr;
}

// The Tiny Chao Garden, on a Game Boy Advance in the second controller port.
constexpr int TINY_PORT = 1;
struct Tiny
{
  tiny_numbers numbers{};
  std::string save;
  int hold = -1;
  tiny_finger finger{};
  tiny_wait wait{};
  std::atomic<unsigned> keys{0};
  std::atomic<int> touch{TINY_NO_TOUCH};
  std::atomic<unsigned> finger_keys{0};
  std::atomic<bool> linked{false};
  std::mutex purse_lock;
  tiny_purse purse{};
  std::atomic<int> left{0};  // how often the player chose "Save & Exit"
  std::atomic<bool> save_now{false};
  std::mutex picture_lock;
  u32 picture[TINY_WIDTH * TINY_HEIGHT]{};
  std::atomic<int> pictures{0};
} s_tiny;

class TinyHost final : public GBAHostInterface
{
public:
  // Dolphin has closed the save by now.
  ~TinyHost() override
  {
    tiny_release(s_tiny.hold);
    s_tiny.hold = -1;
    s_tiny.linked = false;
    s_tiny.pictures = 0;
  }
  void GameChanged() override {}
  void FrameEnded(std::span<const u32> picture) override
  {
    if (picture.size() != std::size(s_tiny.picture))
      return;
    std::lock_guard guard(s_tiny.picture_lock);
    std::copy(picture.begin(), picture.end(), s_tiny.picture);
    ++s_tiny.pictures;
  }
};
}  // namespace

// What dolphin.patch asks for, all of it on the thread that runs the Game Boy Advance.
extern "C" const char* EmeraldGarden_TinySave()
{
  // A level that just ended may still be closing it.
  s_tiny.hold = tiny_hold(s_tiny.save.c_str(), 2000);
  return s_tiny.hold < 0 ? "" : s_tiny.save.c_str();
}
extern "C" bool EmeraldGarden_TinyStart(mCore* core)
{
  if (s_tiny.hold >= 0 && tiny_enter(core, &s_tiny.numbers))
    return true;
  LOGW("no Tiny Chao Garden");
  return false;
}
extern "C" unsigned EmeraldGarden_TinyKeys()
{
  return s_tiny.keys | s_tiny.finger_keys;
}
extern "C" void EmeraldGarden_TinyTurn(mCore* core)
{
  s_tiny.finger_keys = tiny_touch(core, &s_tiny.numbers, &s_tiny.finger, s_tiny.touch);
  s_tiny.linked = tiny_linked(core, &s_tiny.numbers);
  const unsigned answer = tiny_answer(core, &s_tiny.numbers, &s_tiny.wait, EmeraldGarden_TinyKeys() != 0);
  {
    std::lock_guard guard(s_tiny.purse_lock);
    tiny_rings(core, &s_tiny.numbers, &s_tiny.purse);
    // Its save is read again, with an older number of rings.
    if ((answer & TINY_AGAIN) || tiny_left(core, &s_tiny.numbers))
      s_tiny.purse.there = false;
  }
  if (answer & TINY_AGAIN)
  {
    core->reset(core);
    tiny_enter(core, &s_tiny.numbers);
    return;
  }
  s_tiny.finger_keys = s_tiny.finger_keys | answer;
  // Not in the middle of an exchange, which it would break off. The garden saves by itself after one.
  if (!s_tiny.linked && s_tiny.save_now.exchange(false))
    tiny_save(core, &s_tiny.numbers);
  // "Save & Exit" would lead to the cartridge's own menu. Here the garden starts again, for the link, and the app puts it away.
  if (tiny_left(core, &s_tiny.numbers))
  {
    ++s_tiny.left;
    core->reset(core);
    tiny_enter(core, &s_tiny.numbers);
  }
}
// The Game Boy Advance is about to be switched off.
extern "C" void EmeraldGarden_TinyStop(mCore* core)
{
  tiny_save(core, &s_tiny.numbers);
}

extern "C" int EmeraldGarden_DiscFd() { return s_disc_fd; }

// ---- what Dolphin's core asks of its front end ----

std::vector<std::string> Host_GetPreferredLocales() { return {}; }
void Host_PPCSymbolsChanged() {}
void Host_PPCBreakpointsChanged() {}
bool Host_UIBlocksControllerState() { return false; }
void Host_Message(HostMessageID id)
{
  if (id == HostMessageID::WMUserJobDispatch || id == HostMessageID::WMUserStop)
    s_host_event.Set();
}
void Host_UpdateTitle(const std::string&) {}
void Host_UpdateDisasmDialog() {}
void Host_JitCacheInvalidation() {}
void Host_JitProfileDataWiped() {}
void Host_RequestRenderWindowSize(int, int) {}
bool Host_RendererHasFocus() { return true; }
bool Host_RendererHasFullFocus() { return true; }
bool Host_RendererIsFullscreen() { return true; }
bool Host_TASInputHasFocus() { return false; }
void Host_YieldToUI() {}
void Host_TitleChanged() {}
void Host_UpdateDiscordClientID(const std::string&) {}
bool Host_UpdateDiscordPresenceRaw(const std::string&, const std::string&, const std::string&, const std::string&,
                                   const std::string&, const std::string&, const int64_t, const int64_t, const int, const int)
{
  return false;
}
std::unique_ptr<GBAHostInterface> Host_CreateGBAHost(std::weak_ptr<HW::GBA::Core>) { return std::make_unique<TinyHost>(); }

// On Linux a process that ends takes Dolphin's objects apart while some of its threads still use them. The save is on the
// disk by then, so the system may take everything back as it is. What was asked for last happens first.
static void EndAtOnce();

// The state of the whole console, to a file (1) or back from one (2). Only from run().
static bool DoState(int what, const std::string& path)
{
  if (what == 1)
  {
    File::Delete(path, File::IfAbsentBehavior::NoConsoleWarning);
    State::SaveAs(Sys(), path);
  }
  else
  {
    State::LoadAs(Sys(), path);
  }
  // Comes after the state, on the same thread.
  auto event = std::make_shared<Common::Event>();
  Core::RunOnCPUThread(Sys(), [event] { event->Set(); });
  if (!event->WaitFor(std::chrono::seconds(8)))
    return false;
  // Another thread writes the file.
  UICommon::FlushUnsavedData();
  return File::Exists(path);
}

static void EndAtOnce()
{
#if defined(EG_DESKTOP) && !defined(_WIN32)
  std::atexit([] { _exit(0); });
#endif
}

extern "C" {

JNIEXPORT jint JNI_OnLoad(JavaVM* vm, void*)
{
  s_vm = vm;
#ifndef EG_DESKTOP
  EmeraldGarden_IDCacheSetJavaVM(vm);
#endif
  JNIEnv* env = nullptr;
  if (vm->GetEnv(reinterpret_cast<void**>(&env), JNI_VERSION_1_6) != JNI_OK)
    return JNI_ERR;
  jclass found = env->FindClass("app/emeraldgarden/Dolphin");
  if (!found)
    return JNI_ERR;
  s_class = static_cast<jclass>(env->NewGlobalRef(found));
  s_on_field = env->GetStaticMethodID(s_class, "onField", "()V");
  s_on_alert = env->GetStaticMethodID(s_class, "onAlert", "(Ljava/lang/String;)V");
  return s_on_field && s_on_alert ? JNI_VERSION_1_6 : JNI_ERR;
}

#define FN(name) Java_app_emeraldgarden_Dolphin_##name

// Once per process. card is a folder of .gci files, or a whole card image ending in .raw.
// wide shows the picture 16:9 and switches on the codes in the user folder's GameSettings.
JNIEXPORT void JNICALL FN(init)(JNIEnv* env, jclass, jstring user_dir, jstring sys_dir, jstring card, jstring backend,
                              jboolean wide)
{
  File::SetSysDirectory(JString(env, sys_dir));
  UICommon::SetUserDirectory(JString(env, user_dir));
  EndAtOnce();
  UICommon::CreateDirectories();
  Common::RegisterMsgAlertHandler(&OnAlert);
#ifndef EG_DESKTOP
  DolphinAnalytics::AndroidSetGetValFunc([](std::string) { return std::string(); });
#endif
  UICommon::Init();

  // Sound leaves through OnAudio.
  Config::SetBase(Config::MAIN_AUDIO_BACKEND, std::string("No Audio Output"));
  Config::SetBase(Config::MAIN_DSP_HLE, true);
  Config::SetBase(Config::MAIN_CPU_THREAD, true);
  Config::SetBase(Config::MAIN_SKIP_IPL, true);
  Config::SetBase(Config::MAIN_OSD_MESSAGES, false);
  Config::SetBase(Config::MAIN_WIIMOTE_CONTINUOUS_SCANNING, false);
  Config::SetBase(Config::MAIN_GFX_BACKEND, JString(env, backend));
  // The whole of the shape the game draws for. Dolphin's other modes keep the border a television had at the sides, 8% here.
  Config::SetBase(Config::GFX_ASPECT_RATIO, AspectMode::CustomStretch);
  Config::SetBase(Config::GFX_CUSTOM_ASPECT_RATIO_WIDTH, wide ? 16 : 4);
  Config::SetBase(Config::GFX_CUSTOM_ASPECT_RATIO_HEIGHT, wide ? 9 : 3);
  Config::SetBase(Config::MAIN_ENABLE_CHEATS, static_cast<bool>(wide));
  // Dolphin's own default. Its big "uber" shaders would hide short hitches, but are heavy work for a handheld.
  Config::SetBase(Config::GFX_SHADER_COMPILATION_MODE, ShaderCompilationMode::Synchronous);
#ifdef EG_DESKTOP
  // As many as window.cpp has contexts for.
  Config::SetBase(Config::GFX_SHADER_PRECOMPILER_THREADS, 3);
#endif
  Config::SetBase(Config::GetInfoForSIDevice(0), SerialInterface::SIDEVICE_GC_CONTROLLER);

  // Only ever the app's own copy of the memory card.
  const std::string card_path = JString(env, card);
  if (card_path.ends_with(".raw"))
  {
    Config::SetBase(Config::MAIN_SLOT_A, ExpansionInterface::EXIDeviceType::MemoryCard);
    Config::SetBase(Config::MAIN_MEMCARD_A_PATH, card_path);
  }
  else
  {
    Config::SetBase(Config::MAIN_SLOT_A, ExpansionInterface::EXIDeviceType::MemoryCardFolder);
    Config::SetBase(Config::MAIN_GCI_FOLDER_A_PATH_OVERRIDE, card_path);
  }
  Config::SetBase(Config::MAIN_SLOT_B, ExpansionInterface::EXIDeviceType::None);

  // UICommon::InitControllers without the USB GameCube adapter, which needs one of Dolphin's Java classes.
  g_controller_interface.Initialize(WindowSystemInfo(WindowSystemType::Android, nullptr, nullptr, nullptr));
  Pad::Initialize();
  Pad::InitializeGBA();
  Keyboard::Initialize();
  Wiimote::Initialize(Wiimote::InitializeMode::DO_NOT_WAIT_FOR_WIIMOTES);
  HotkeyManagerEmu::Initialize();
  FreeLook::Initialize();
  Touch::RegisterGameCubeInputOverrider(0);
  for (int i = Touch::FIRST_GC_CONTROL; i <= Touch::LAST_GC_CONTROL; ++i)
    Touch::SetControlState(0, static_cast<Touch::ControlID>(i), 0);
}

static std::unique_ptr<DiscIO::Volume> OpenDisc(JNIEnv* env, jint fd)
{
  s_disc_fd = fd;
#ifdef EG_DESKTOP
  // There the number stands for a path.
  jclass files = env->FindClass("android/os/ParcelFileDescriptor");
  DISC = JString(env, static_cast<jstring>(env->CallStaticObjectMethod(files, env->GetStaticMethodID(files, "path", "(I)Ljava/lang/String;"), fd)));
#endif
  return DiscIO::CreateVolume(DISC);
}

// Goes through the disc's own list of files, in all folders: name, offset, size. Ends when it gets true.
// Dolphin's list turns every name from Japanese text to UTF-8 first, which Android cannot do: there, all names come out empty.
static void EachFile(const DiscIO::Volume& volume, const std::function<bool(const std::string&, u64, u32)>& one)
{
  constexpr u64 ENTRY = 12;
  const auto at = DiscIO::GetFSTOffset(volume, DiscIO::PARTITION_NONE);
  const auto size = DiscIO::GetFSTSize(volume, DiscIO::PARTITION_NONE);
  if (!at || !size || *size < ENTRY || *size > (16 << 20))
    return;
  std::vector<u8> list(*size);
  if (!volume.Read(*at, list.size(), list.data(), DiscIO::PARTITION_NONE))
    return;
  const auto word = [&](u64 i) { return u32(list[i]) << 24 | u32(list[i + 1]) << 16 | u32(list[i + 2]) << 8 | u32(list[i + 3]); };
  const u64 count = word(8), names = count * ENTRY;
  if (names > list.size())
    return;
  for (u64 i = 1; i < count; ++i)
  {
    const u32 name = word(i * ENTRY);
    // The top byte says folder.
    if (name >> 24 != 0)
      continue;
    std::string text;
    for (u64 c = names + name; c < list.size() && list[c] != 0; ++c)
      text += list[c] >= 'a' && list[c] <= 'z' ? char(list[c] - 32) : char(list[c]);
    if (one(text, u64(word(i * ENTRY + 4)), word(i * ENTRY + 8)))
      return;
  }
}

// The file with this name on the disc, in any folder, or with "" its program. Null when it is not there.
// With "*" it is the names of all files, in capitals, one in each line. A wanted name is in capitals too.
JNIEXPORT jbyteArray JNICALL FN(discFile)(JNIEnv* env, jclass, jint fd, jstring name)
{
  constexpr u64 MOST = 32 << 20;
  const auto volume = OpenDisc(env, fd);
  if (!volume)
    return nullptr;
  const std::string wanted = JString(env, name);
  std::vector<u8> out;
  if (wanted.empty())
  {
    const auto at = DiscIO::GetBootDOLOffset(*volume, DiscIO::PARTITION_NONE);
    const auto size = at ? DiscIO::GetBootDOLSize(*volume, DiscIO::PARTITION_NONE, *at) : std::nullopt;
    if (!size || *size == 0 || *size > MOST)
      return nullptr;
    out.resize(*size);
    if (!volume->Read(*at, *size, out.data(), DiscIO::PARTITION_NONE))
      return nullptr;
  }
  else if (wanted == "*")
  {
    EachFile(*volume, [&](const std::string& file, u64, u32) {
      out.insert(out.end(), file.begin(), file.end());
      out.push_back('\n');
      return false;
    });
  }
  else
  {
    bool read = false;
    EachFile(*volume, [&](const std::string& file, u64 at, u32 size) {
      if (file != wanted || size == 0 || size > MOST)
        return false;
      out.resize(size);
      read = volume->Read(at, size, out.data(), DiscIO::PARTITION_NONE);
      return true;
    });
    if (!read)
      return nullptr;
  }
  const jbyteArray array = env->NewByteArray(static_cast<jsize>(out.size()));
  if (array)
    env->SetByteArrayRegion(array, 0, static_cast<jsize>(out.size()), reinterpret_cast<const jbyte*>(out.data()));
  return array;
}

// "GSNE8P 0 title" (id, revision, title) for a disc Dolphin can read, else null. The descriptor stays ours.
JNIEXPORT jstring JNICALL FN(setDisc)(JNIEnv* env, jclass, jint fd)
{
  const auto volume = OpenDisc(env, fd);
  if (!volume)
    return nullptr;
  const std::string out = volume->GetGameID() + " " + std::to_string(volume->GetRevision().value_or(0)) + " " + volume->GetInternalName();
  return env->NewStringUTF(out.c_str());
}

JNIEXPORT void JNICALL FN(setSurface)(JNIEnv* env, jclass, jobject surface)
{
  if (!surface)
  {
    // The renderer cannot run without a surface.
    while (s_booting)
      std::this_thread::sleep_for(std::chrono::milliseconds(1));
    if (Core::GetState(Sys()) == Core::State::Running)
      Core::SetState(Sys(), Core::State::Paused);
  }
  std::lock_guard guard(s_surface_lock);
  if (s_surface)
  {
    if (g_presenter)
      g_presenter->ChangeSurface(nullptr);
    ANativeWindow_release(s_surface);
    s_surface = nullptr;
  }
  if (surface)
  {
    s_surface = ANativeWindow_fromSurface(env, surface);
    if (g_presenter)
      g_presenter->ChangeSurface(s_surface);
  }
  s_surface_cv.notify_all();
}

// Boots the disc and runs it until stop(). 0 after a stop, 1 when it did not boot.
JNIEXPORT jint JNICALL FN(run)(JNIEnv*, jclass)
{
  auto boot = BootParameters::GenerateFromFile(DISC);
  if (!boot)
    return 1;
  const Common::EventHook field = Sys().GetVideoEvents().vi_end_field_event.Register(&OnField);
  std::unique_lock guard(s_surface_lock);
  s_surface_cv.wait(guard, [] { return s_surface != nullptr || s_stop.load(); });
  if (s_stop)
    return 0;
  s_booting = true;
  const WindowSystemInfo wsi(WindowSystemType::Android, nullptr, s_surface, s_surface);
  const bool booted = BootManager::BootCore(Sys(), std::move(boot), wsi);
  while (booted && Core::GetState(Sys()) == Core::State::Starting)
    std::this_thread::sleep_for(std::chrono::milliseconds(10));
  s_booting = false;
  guard.unlock();
  if (!booted || !Core::IsRunning(Sys()))
    return 1;
  StartAudio();
  LOGI("game started");
  while (Core::IsRunning(Sys()))
  {
    s_host_event.WaitFor(std::chrono::milliseconds(100));
    if (const int what = s_ask.exchange(0); what != 0)
    {
      s_ask_worked = !s_stop && DoState(what, s_ask_path);
      s_ask_done.Set();
    }
    if (s_stop)
    {
      StopAudio();
      Core::Stop(Sys());
    }
    Core::HostDispatchJobs(Sys());
  }
  StopAudio();
  Core::Shutdown(Sys());
  LOGI("game stopped");
  EndAtOnce();
  return 0;
}

// Only asks, so it is safe on any thread, onField's too. run() returns once the memory card is on the disk.
JNIEXPORT void JNICALL FN(stop)(JNIEnv*, jclass)
{
  s_stop = true;
  s_surface_cv.notify_all();
  s_host_event.Set();
}

// Keeps the console as it is in a file, or brings it back. Waits, so never call it from onField().
JNIEXPORT jboolean JNICALL FN(state)(JNIEnv* env, jclass, jstring path, jboolean back)
{
  const std::string name = JString(env, path);
  std::lock_guard guard(s_ask_lock);
  if (!Core::IsRunning(Sys()) || s_stop || (back && !File::Exists(name)))
    return JNI_FALSE;
  s_ask_done.Reset();
  s_ask_path = name;
  s_ask = back ? 2 : 1;
  s_host_event.Set();
  if (!s_ask_done.WaitFor(std::chrono::seconds(12)))
    return JNI_FALSE;
  return s_ask_worked;
}

JNIEXPORT void JNICALL FN(setPaused)(JNIEnv*, jclass, jboolean paused)
{
  if (Core::IsRunning(Sys()))
    Core::SetState(Sys(), paused ? Core::State::Paused : Core::State::Running);
}

// control is Dolphin's GCPAD_ number (Dolphin.Pad). Buttons and triggers 0..1, sticks -1..1.
JNIEXPORT void JNICALL FN(setControl)(JNIEnv*, jclass, jint control, jfloat value)
{
  if (control >= Touch::FIRST_GC_CONTROL && control <= Touch::LAST_GC_CONTROL)
    Touch::SetControlState(0, static_cast<Touch::ControlID>(control), value);
}

// As fast as it can, silently, or at the console's speed.
JNIEXPORT void JNICALL FN(setFast)(JNIEnv*, jclass, jboolean fast)
{
  s_muted = fast;
  Config::SetCurrent(Config::MAIN_EMULATION_SPEED, fast ? 0.0f : 1.0f);
}

// Plugs the Tiny Chao Garden in while the game runs. The numbers are those of tiny_garden.h.
JNIEXPORT void JNICALL FN(tinyStart)(JNIEnv* env, jclass, jstring rom, jstring save, jintArray numbers)
{
  static_assert(sizeof(tiny_numbers) == TINY_NUMBERS * sizeof(jint));
  if (env->GetArrayLength(numbers) != TINY_NUMBERS)
    return;
  env->GetIntArrayRegion(numbers, 0, TINY_NUMBERS, reinterpret_cast<jint*>(&s_tiny.numbers));
  s_tiny.save = JString(env, save);
  Config::SetBase(Config::MAIN_GBA_ROM_PATHS[TINY_PORT], JString(env, rom));
  // The Chao Garden has its own music.
  if (auto* stream = Sys().GetSoundStream(); stream && stream->GetMixer())
    stream->GetMixer()->SetGBAVolume(TINY_PORT, 0, 0);
  Config::SetBase(Config::GetInfoForSIDevice(TINY_PORT), SerialInterface::SIDEVICE_GC_GBA_EMULATED);
}

// Buttons are the bits of the Game Boy Advance. touch is x * 256 + y on its picture, or -1.
JNIEXPORT void JNICALL FN(tinyKeys)(JNIEnv*, jclass, jint keys, jint touch)
{
  s_tiny.keys = keys;
  s_tiny.touch = touch;
}

// The rings the garden has from now on. With join its own ones, from before the app shared them, count on top.
JNIEXPORT void JNICALL FN(tinyPurse)(JNIEnv*, jclass, jint total, jboolean join)
{
  std::lock_guard guard(s_tiny.purse_lock);
  s_tiny.purse = {};
  s_tiny.purse.on = true;
  s_tiny.purse.join = join;
  s_tiny.purse.total = total;
}

// Adds rings to the garden, or takes some. Gives what the player won and spent there since the last call, or the smallest
// number while the garden has not got its rings or talks to the game.
JNIEXPORT jint JNICALL FN(tinyRings)(JNIEnv*, jclass, jint add)
{
  std::lock_guard guard(s_tiny.purse_lock);
  s_tiny.purse.add += add;
  if (!s_tiny.purse.there)
    return std::numeric_limits<jint>::min();
  return std::exchange(s_tiny.purse.change, 0);
}

// Its own save, soon.
JNIEXPORT void JNICALL FN(tinySave)(JNIEnv*, jclass) { s_tiny.save_now = true; }

JNIEXPORT jboolean JNICALL FN(tinyLinked)(JNIEnv*, jclass) { return s_tiny.linked; }

JNIEXPORT jint JNICALL FN(tinyLeft)(JNIEnv*, jclass) { return s_tiny.left; }

// Copies the picture and gives its number, 0 before the first one.
JNIEXPORT jint JNICALL FN(tinyPicture)(JNIEnv* env, jclass, jobject bitmap)
{
  AndroidBitmapInfo info;
  void* pixels = nullptr;
  if (!s_tiny.pictures || AndroidBitmap_getInfo(env, bitmap, &info) < 0 || info.width != TINY_WIDTH ||
      info.height != TINY_HEIGHT || AndroidBitmap_lockPixels(env, bitmap, &pixels) < 0)
  {
    return 0;
  }
  {
    std::lock_guard guard(s_tiny.picture_lock);
    for (int y = 0; y < TINY_HEIGHT; ++y)
      for (int x = 0; x < TINY_WIDTH; ++x)
        reinterpret_cast<u32*>(static_cast<u8*>(pixels) + y * info.stride)[x] = s_tiny.picture[y * TINY_WIDTH + x] | 0xFF000000;
  }
  AndroidBitmap_unlockPixels(env, bitmap);
  return s_tiny.pictures;
}

// Where the game ends its scene and where it copies to around its shadows. Call before run().
JNIEXPORT void JNICALL FN(setScene)(JNIEnv*, jclass, jint scene_end, jint shadow_marker)
{
  EmeraldGarden::scene_end_function = static_cast<u32>(scene_end);
  EmeraldGarden::shadow_marker = static_cast<u32>(shadow_marker);
}

// Any time after init(). resolution and shadows are times the console's, samples is 1 for no MSAA, and blur is a part of
// the picture's height, 0 for none. Dolphin takes them over at its next frame.
JNIEXPORT void JNICALL FN(setGraphics)(JNIEnv*, jclass, jint resolution, jint samples, jboolean every_sample,
                                     jboolean smooth, jint shadows, jfloat blur)
{
  EmeraldGarden::shadow_scale = shadows;
  EmeraldGarden::blur = blur;
  const Config::ConfigChangeCallbackGuard guard;
  Config::SetBase(Config::GFX_EFB_SCALE, static_cast<int>(resolution));
  Config::SetBase(Config::GFX_MSAA, static_cast<u32>(samples));
  Config::SetBase(Config::GFX_SSAA, static_cast<bool>(every_sample));
  Config::SetBase(Config::GFX_ENHANCE_POST_SHADER, std::string(smooth ? "FXAA" : ""));
}

// The distance that stays sharp, or 0 for no blur right now.
JNIEXPORT void JNICALL FN(setFocus)(JNIEnv*, jclass, jfloat distance)
{
  EmeraldGarden::focus = distance;
}

// For the report: the samples the device really gives, and how often the scene ended, was blurred, and had a shadow made larger.
JNIEXPORT void JNICALL FN(graphicsWork)(JNIEnv* env, jclass, jintArray out)
{
  const jint values[4] = {static_cast<jint>(g_ActiveConfig.iMultisamples), static_cast<jint>(EmeraldGarden::scene_ends),
                          static_cast<jint>(EmeraldGarden::blurs), static_cast<jint>(EmeraldGarden::shadows)};
  env->SetIntArrayRegion(out, 0, 4, values);
}

// Frames per second, video fields per second, and percent of the console's speed, and the loudest sound since the
// last call, 0 to 1. -1 without a sound output.
JNIEXPORT void JNICALL FN(speed)(JNIEnv* env, jclass, jfloatArray out)
{
  auto& metrics = Sys().GetPerfMetrics();
  const jfloat values[4] = {static_cast<float>(metrics.GetFPS()), static_cast<float>(metrics.GetVPS()),
                            static_cast<float>(metrics.GetSpeed() * 100),
                            s_audio ? static_cast<float>(s_peak.exchange(0)) / 32768.0f : -1.0f};
  env->SetFloatArrayRegion(out, 0, 4, values);
}

// Memory, big-endian. Only from onField(). Reads give 0 and writes give false outside the game's memory.
JNIEXPORT jint JNICALL FN(read32)(JNIEnv*, jclass, jint address)
{
  const u8* at = Ram(address, 4);
  return at ? static_cast<jint>(Common::swap32(at)) : 0;
}

JNIEXPORT jint JNICALL FN(read16)(JNIEnv*, jclass, jint address)
{
  const u8* at = Ram(address, 2);
  return at ? static_cast<jint>(Common::swap16(at)) : 0;
}

JNIEXPORT jint JNICALL FN(read8)(JNIEnv*, jclass, jint address)
{
  const u8* at = Ram(address, 1);
  return at ? *at : 0;
}

JNIEXPORT jboolean JNICALL FN(write)(JNIEnv*, jclass, jint address, jint value, jint size)
{
  u8* at = Ram(address, size);
  if (!at)
    return JNI_FALSE;
  for (int i = 0; i < size; ++i)
    at[i] = static_cast<u8>(value >> (8 * (size - 1 - i)));
  return JNI_TRUE;
}

// The first place in [from, to) holding these two words, or 0.
JNIEXPORT jint JNICALL FN(find)(JNIEnv*, jclass, jint from, jint to, jint first, jint second)
{
  const u32 start = from, end = to;
  if (end <= start || !Ram(start, end - start))
    return 0;
  for (u32 at = start; at + 8 <= end; at += 4)
    if (Common::swap32(Ram(at, 4)) == static_cast<u32>(first) && Common::swap32(Ram(at + 4, 4)) == static_cast<u32>(second))
      return static_cast<jint>(at);
  return 0;
}

}  // extern "C"
