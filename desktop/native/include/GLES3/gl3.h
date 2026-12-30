// OpenGL 3.3 for stage.c and window.c. The addresses come from GLFW, which has made the context.
#pragma once
#include <stdbool.h>
#include <GL/glcorearb.h>
#ifdef __cplusplus
extern "C" {
#endif
#define EG_GL(X) \
    X(glActiveTexture, PFNGLACTIVETEXTUREPROC) \
    X(glAttachShader, PFNGLATTACHSHADERPROC) \
    X(glBindFramebuffer, PFNGLBINDFRAMEBUFFERPROC) \
    X(glBindTexture, PFNGLBINDTEXTUREPROC) \
    X(glBindVertexArray, PFNGLBINDVERTEXARRAYPROC) \
    X(glBlitFramebuffer, PFNGLBLITFRAMEBUFFERPROC) \
    X(glCheckFramebufferStatus, PFNGLCHECKFRAMEBUFFERSTATUSPROC) \
    X(glClear, PFNGLCLEARPROC) \
    X(glClearColor, PFNGLCLEARCOLORPROC) \
    X(glClientWaitSync, PFNGLCLIENTWAITSYNCPROC) \
    X(glCompileShader, PFNGLCOMPILESHADERPROC) \
    X(glCreateProgram, PFNGLCREATEPROGRAMPROC) \
    X(glCreateShader, PFNGLCREATESHADERPROC) \
    X(glDeleteFramebuffers, PFNGLDELETEFRAMEBUFFERSPROC) \
    X(glDeleteShader, PFNGLDELETESHADERPROC) \
    X(glDeleteSync, PFNGLDELETESYNCPROC) \
    X(glDeleteTextures, PFNGLDELETETEXTURESPROC) \
    X(glDisable, PFNGLDISABLEPROC) \
    X(glDrawArrays, PFNGLDRAWARRAYSPROC) \
    X(glEnable, PFNGLENABLEPROC) \
    X(glFenceSync, PFNGLFENCESYNCPROC) \
    X(glFinish, PFNGLFINISHPROC) \
    X(glFlush, PFNGLFLUSHPROC) \
    X(glFramebufferTexture2D, PFNGLFRAMEBUFFERTEXTURE2DPROC) \
    X(glGenFramebuffers, PFNGLGENFRAMEBUFFERSPROC) \
    X(glGenTextures, PFNGLGENTEXTURESPROC) \
    X(glGenVertexArrays, PFNGLGENVERTEXARRAYSPROC) \
    X(glGetError, PFNGLGETERRORPROC) \
    X(glGetIntegerv, PFNGLGETINTEGERVPROC) \
    X(glGetProgramiv, PFNGLGETPROGRAMIVPROC) \
    X(glGetShaderInfoLog, PFNGLGETSHADERINFOLOGPROC) \
    X(glGetShaderiv, PFNGLGETSHADERIVPROC) \
    X(glGetUniformLocation, PFNGLGETUNIFORMLOCATIONPROC) \
    X(glLinkProgram, PFNGLLINKPROGRAMPROC) \
    X(glPixelStorei, PFNGLPIXELSTOREIPROC) \
    X(glShaderSource, PFNGLSHADERSOURCEPROC) \
    X(glTexImage2D, PFNGLTEXIMAGE2DPROC) \
    X(glTexParameteri, PFNGLTEXPARAMETERIPROC) \
    X(glTexSubImage2D, PFNGLTEXSUBIMAGE2DPROC) \
    X(glUniform1f, PFNGLUNIFORM1FPROC) \
    X(glUniform1i, PFNGLUNIFORM1IPROC) \
    X(glUniform2f, PFNGLUNIFORM2FPROC) \
    X(glUniform4f, PFNGLUNIFORM4FPROC) \
    X(glUseProgram, PFNGLUSEPROGRAMPROC) \
    X(glViewport, PFNGLVIEWPORTPROC) \
    X(glWaitSync, PFNGLWAITSYNCPROC)
#define EG_DECLARE(name, type) extern type eg_##name;
EG_GL(EG_DECLARE)
#define glActiveTexture eg_glActiveTexture
#define glAttachShader eg_glAttachShader
#define glBindFramebuffer eg_glBindFramebuffer
#define glBindTexture eg_glBindTexture
#define glBindVertexArray eg_glBindVertexArray
#define glBlitFramebuffer eg_glBlitFramebuffer
#define glCheckFramebufferStatus eg_glCheckFramebufferStatus
#define glClear eg_glClear
#define glClearColor eg_glClearColor
#define glClientWaitSync eg_glClientWaitSync
#define glCompileShader eg_glCompileShader
#define glCreateProgram eg_glCreateProgram
#define glCreateShader eg_glCreateShader
#define glDeleteFramebuffers eg_glDeleteFramebuffers
#define glDeleteShader eg_glDeleteShader
#define glDeleteSync eg_glDeleteSync
#define glDeleteTextures eg_glDeleteTextures
#define glDisable eg_glDisable
#define glDrawArrays eg_glDrawArrays
#define glEnable eg_glEnable
#define glFenceSync eg_glFenceSync
#define glFinish eg_glFinish
#define glFlush eg_glFlush
#define glFramebufferTexture2D eg_glFramebufferTexture2D
#define glGenFramebuffers eg_glGenFramebuffers
#define glGenTextures eg_glGenTextures
#define glGenVertexArrays eg_glGenVertexArrays
#define glGetError eg_glGetError
#define glGetIntegerv eg_glGetIntegerv
#define glGetProgramiv eg_glGetProgramiv
#define glGetShaderInfoLog eg_glGetShaderInfoLog
#define glGetShaderiv eg_glGetShaderiv
#define glGetUniformLocation eg_glGetUniformLocation
#define glLinkProgram eg_glLinkProgram
#define glPixelStorei eg_glPixelStorei
#define glShaderSource eg_glShaderSource
#define glTexImage2D eg_glTexImage2D
#define glTexParameteri eg_glTexParameteri
#define glTexSubImage2D eg_glTexSubImage2D
#define glUniform1f eg_glUniform1f
#define glUniform1i eg_glUniform1i
#define glUniform2f eg_glUniform2f
#define glUniform4f eg_glUniform4f
#define glUseProgram eg_glUseProgram
#define glViewport eg_glViewport
#define glWaitSync eg_glWaitSync
// Once, with a context current. False when it has not all of them.
bool eg_gl_open(void *(*find)(const char *));
#ifdef __cplusplus
}
#endif
