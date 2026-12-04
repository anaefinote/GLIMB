// Compile vertex+fragment shader pairs with the Mesa iris driver (on a fake Intel GPU via drm-shim)
// and draw once into an FBO so the final variant of each program is compiled.
#include <EGL/egl.h>
#include <EGL/eglext.h>
#define GL_GLEXT_PROTOTYPES
#include <GL/gl.h>
#include <GL/glext.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
static char *rd(const char *p){FILE*f=fopen(p,"rb");if(!f){perror(p);exit(1);}fseek(f,0,2);long n=ftell(f);rewind(f);char*b=malloc(n+1);fread(b,1,n,f);b[n]=0;fclose(f);return b;}
static GLuint sh(GLenum t,const char*p){GLuint s=glCreateShader(t);const char*src=rd(p);glShaderSource(s,1,&src,0);glCompileShader(s);GLint ok;glGetShaderiv(s,GL_COMPILE_STATUS,&ok);if(!ok){char l[4096];glGetShaderInfoLog(s,4096,0,l);fprintf(stderr,"%s: %s\n",p,l);exit(1);}return s;}
int main(int c,char**v){
  PFNEGLGETPLATFORMDISPLAYEXTPROC gpd=(void*)eglGetProcAddress("eglGetPlatformDisplayEXT");
  EGLDisplay d=gpd(EGL_PLATFORM_SURFACELESS_MESA,EGL_DEFAULT_DISPLAY,0);
  if(!eglInitialize(d,0,0)){fprintf(stderr,"egl init failed\n");return 1;}
  eglBindAPI(EGL_OPENGL_API);
  EGLint ca[]={EGL_CONTEXT_MAJOR_VERSION,3,EGL_CONTEXT_MINOR_VERSION,3,EGL_CONTEXT_OPENGL_PROFILE_MASK,EGL_CONTEXT_OPENGL_CORE_PROFILE_BIT,EGL_NONE};
  EGLContext x=eglCreateContext(d,EGL_NO_CONFIG_KHR,EGL_NO_CONTEXT,ca);
  eglMakeCurrent(d,EGL_NO_SURFACE,EGL_NO_SURFACE,x);
  fprintf(stderr,"RENDERER: %s\n",glGetString(GL_RENDERER));
  int integer=c>4&&!strcmp(v[4],"uint");
  GLuint p=glCreateProgram();glAttachShader(p,sh(GL_VERTEX_SHADER,v[1]));glAttachShader(p,sh(GL_FRAGMENT_SHADER,v[2]));glLinkProgram(p);
  GLint ok;glGetProgramiv(p,GL_LINK_STATUS,&ok);if(!ok){char l[4096];glGetProgramInfoLog(p,4096,0,l);fprintf(stderr,"link: %s\n",l);return 1;}
  GLuint tex[2],fb,va,vb;glGenTextures(2,tex);
  GLenum fmt=!strcmp(v[3],"16f")?GL_RGBA16F:!strcmp(v[3],"r11")?GL_R11F_G11F_B10F:integer?GL_RGBA8UI:GL_RGBA8;
  for(int i=0;i<2;i++){glBindTexture(GL_TEXTURE_2D,tex[i]);glTexStorage2D(GL_TEXTURE_2D,1,i==0?(integer?GL_RGBA8UI:fmt):fmt,64,64);
    glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_NEAREST);glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,GL_NEAREST);}
  glGenFramebuffers(1,&fb);glBindFramebuffer(GL_FRAMEBUFFER,fb);glFramebufferTexture2D(GL_FRAMEBUFFER,GL_COLOR_ATTACHMENT0,GL_TEXTURE_2D,tex[1],0);
  float q[]={-1,-1,0,0,3,-1,2,0,-1,3,0,2};glGenVertexArrays(1,&va);glBindVertexArray(va);glGenBuffers(1,&vb);glBindBuffer(GL_ARRAY_BUFFER,vb);glBufferData(GL_ARRAY_BUFFER,sizeof q,q,GL_STATIC_DRAW);
  glVertexAttribPointer(0,2,GL_FLOAT,0,16,0);glVertexAttribPointer(1,2,GL_FLOAT,0,16,(void*)8);glEnableVertexAttribArray(0);glEnableVertexAttribArray(1);
  glUseProgram(p);glActiveTexture(GL_TEXTURE0);glBindTexture(GL_TEXTURE_2D,tex[0]);glUniform1i(glGetUniformLocation(p,"uChannel0"),0);
  glUniform1i(glGetUniformLocation(p,"uRadI"),6);glUniform1f(glGetUniformLocation(p,"uRad"),6.0f);
  glViewport(0,0,64,64);glDrawArrays(GL_TRIANGLES,0,3);glFinish();
  fprintf(stderr,"drawn, GL error %x\n",glGetError());return 0;}
