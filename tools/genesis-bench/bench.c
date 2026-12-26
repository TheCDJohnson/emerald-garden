// Minimal libretro frontend: unthrottled run, per-frame RAM read, kill detector, save-state timing.
#include <dlfcn.h>
#include <stdarg.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <time.h>
#include "libretro.h"
static const char *dir="."; static long nv; static unsigned long vh;
static void lg(enum retro_log_level l,const char*f,...){ if(l>=RETRO_LOG_ERROR){va_list a;va_start(a,f);vfprintf(stderr,f,a);va_end(a);} }
static bool env(unsigned c,void*d){ switch(c){
 case RETRO_ENVIRONMENT_SET_PIXEL_FORMAT: case RETRO_ENVIRONMENT_SET_SUPPORT_NO_GAME: return true;
 case RETRO_ENVIRONMENT_GET_SYSTEM_DIRECTORY: case RETRO_ENVIRONMENT_GET_SAVE_DIRECTORY: *(const char**)d=dir; return true;
 case RETRO_ENVIRONMENT_GET_LOG_INTERFACE: ((struct retro_log_callback*)d)->log=lg; return true; }
 return false; }
static void vid(const void*p,unsigned w,unsigned h,size_t s){ if(p){nv++; for(size_t i=0;i<s*h;i+=97) vh=vh*31+((const unsigned char*)p)[i];} }
static void aud(int16_t a,int16_t b){} static size_t audb(const int16_t*d,size_t n){return n;}
static void poll(void){} static int16_t inp(unsigned a,unsigned b,unsigned c,unsigned d){return 0;}
static double now(void){struct timespec t;clock_gettime(CLOCK_MONOTONIC,&t);return t.tv_sec*1e3+t.tv_nsec/1e6;}
static int cmp(const void*a,const void*b){double x=*(double*)a,y=*(double*)b;return x<y?-1:x>y;}
#define F(n) __typeof__(n)*p_##n=(void*)dlsym(h,#n); if(!p_##n){puts("missing " #n);return 1;}
static int sw=1; static unsigned char ram[65536],old[65536];
static unsigned r8(const unsigned char*m,unsigned a){return m[(a&0xFFFF)^sw];}
int main(int c,char**v){ int N=atoi(v[3]),rd=atoi(v[4]); void*h=dlopen(v[1],RTLD_NOW); if(!h){puts(dlerror());return 1;}
 F(retro_set_environment)F(retro_set_video_refresh)F(retro_set_audio_sample)F(retro_set_audio_sample_batch)F(retro_set_input_poll)F(retro_set_input_state)
 F(retro_init)F(retro_load_game)F(retro_run)F(retro_get_memory_data)F(retro_get_memory_size)F(retro_serialize_size)F(retro_serialize)F(retro_unserialize)F(retro_get_system_info)F(retro_get_system_av_info)
 p_retro_set_environment(env);p_retro_set_video_refresh(vid);p_retro_set_audio_sample(aud);p_retro_set_audio_sample_batch(audb);p_retro_set_input_poll(poll);p_retro_set_input_state(inp);p_retro_init();
 FILE*f=fopen(v[2],"rb");static unsigned char rom[1<<22];size_t n=fread(rom,1,sizeof rom,f);fclose(f);
 struct retro_system_info si={0};p_retro_get_system_info(&si);struct retro_game_info g={v[2],si.need_fullpath?0:rom,si.need_fullpath?0:n,0}; if(!p_retro_load_game(&g)){puts("load failed");return 1;}
 struct retro_system_av_info av={0};p_retro_get_system_av_info(&av);unsigned char*m=0;double*t=malloc(N*sizeof*t);int kills=0,first=1;unsigned char paid[256]={0};double rt=0;
 for(int i=0;i<30;i++)p_retro_run();
 m=p_retro_get_memory_data(RETRO_MEMORY_SYSTEM_RAM); size_t ms=p_retro_get_memory_size(RETRO_MEMORY_SYSTEM_RAM);
 if(!m){puts("no system RAM");return 1;}
 sw = m[0xF600]==0x0C?0:1;
 for(int i=0;i<N;i++){double a=now();p_retro_run();
  if(rd){double b=now();memcpy(ram,m,65536);
   if(!first)for(unsigned o=0xB400;o<0xD000;o+=0x40){unsigned was=r8(old,o),is=r8(ram,o);
    if(is==0x27&&was&&was!=0x27){unsigned s=r8(ram,o+0x23);if(!s||!paid[s]){paid[s]=1;kills++;}}}
   memcpy(old,ram,65536);first=0;rt+=now()-b;}
  t[i]=now()-a;}
 double sum=0;for(int i=0;i<N;i++)sum+=t[i];qsort(t,N,sizeof*t,cmp);
 size_t ss=p_retro_serialize_size();void*sb=malloc(ss);double a=now();int ok=p_retro_serialize(sb,ss);double b=now();int ok2=p_retro_unserialize(sb,ss);double d=now();
 unsigned frames=r8(m,0)<<24|r8(m,1)<<16|r8(m,2)<<8|r8(m,3);
 printf("mean %.3f ms  p99 %.3f  max %.3f  (%.0f fps)  read %.4f ms/f  ram=%zu order=%s  truth kills %u decoys %u  detected %d  vints %u  video %ld hash %lx  state %zu B save %.2f load %.2f ok %d%d\n",sum/N,t[N*99/100],t[N-1],1000*N/sum,rt/N,ms,sw?"swapped":"big",r8(m,4)<<8|r8(m,5),r8(m,6)<<8|r8(m,7),kills,frames,nv,vh,ss,b-a,d-b,ok,ok2);return 0;}
