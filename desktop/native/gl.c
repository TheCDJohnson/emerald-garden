#include "include/GLES3/gl3.h"
#define EG_DEFINE(name, type) type eg_##name;
EG_GL(EG_DEFINE)
bool eg_gl_open(void *(*find)(const char *)) {
#define EG_FIND(name, type) if (!(eg_##name = (type)find(#name))) return false;
    EG_GL(EG_FIND)
    return true;
}
