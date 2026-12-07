/* Optional native adapter. Requires libmobi 0.12, built with XML writer enabled and DRM disabled. */
#include <jni.h>
#include <mobi.h>
#include <stdio.h>
#include <stdint.h>
#include <string.h>
#include <ctype.h>
#include <stdbool.h>
#include <sys/stat.h>
#include "native_limits.h"
#define LIMIT ((size_t)512*1024*1024)
#define ONE ((size_t)64*1024*1024)
#define JNI_FN(n) Java_org_calibreport_probe_NativeFormats_##n
static int write_parts(const char *dir, MOBIPart *p,const char *prefix, size_t *count,size_t *total,int *opf){
    for(;p;p=p->next){if(++*count>16380)return 0;if(!p->size)continue;if(!p->data||p->size>ONE||p->size>LIMIT-*total)return 0;
        MOBIFileMeta meta=mobi_get_filemeta_by_type(p->type);const char *ext=meta.extension;if(!ext||strlen(ext)==0||strlen(ext)>10)return 0;
        for(const char *c=ext;*c;c++)if(!isalnum((unsigned char)*c))return 0;
        char path[2048];int n;
        if(p->type==T_OPF){if((*opf)++)return 0;n=snprintf(path,sizeof(path),"%s/content.opf",dir);}
        else n=snprintf(path,sizeof(path),"%s/%s%05zu.%s",dir,prefix,p->uid,ext);
        if(n<0||(size_t)n>=sizeof(path))return 0;
        FILE *f=fopen(path,"wbx");if(!f)return 0;size_t written=fwrite(p->data,1,p->size,f);int closed=fclose(f);if(written!=p->size||closed)return 0;*total+=written;
    }return 1;
}
JNIEXPORT jint JNICALL JNI_FN(unpackAzw3)(JNIEnv *env,jclass cls,jstring file,jstring directory){
    (void)cls;int result=1;MOBIData *m=NULL;MOBIRawml *raw=NULL;const char *in=NULL,*out=NULL;
    if(!file||!directory)goto end;in=(*env)->GetStringUTFChars(env,file,NULL);out=(*env)->GetStringUTFChars(env,directory,NULL);if(!in||!out)goto end;
    struct stat st; if(stat(in,&st)!=0||!S_ISREG(st.st_mode)||st.st_size<=0||(uint64_t)st.st_size>SHUHENG_AZW3_FILE){result=4;goto end;}
    m=mobi_init();if(!m)goto end;MOBI_RET r=mobi_load_filename(m,in);if(r!=MOBI_SUCCESS){if(r==MOBI_FILE_ENCRYPTED||r==MOBI_DRM_UNSUPPORTED)result=2;goto end;}
    if(mobi_is_encrypted(m)||!mobi_is_kf8(m)||mobi_is_replica(m)){result=2;goto end;}
    if(mobi_get_text_maxsize(m)>128u*1024u*1024u){result=3;goto end;}
    raw=mobi_init_rawml(m);if(!raw)goto end;if(mobi_parse_rawml_opt(raw,m,true,false,true)!=MOBI_SUCCESS||!raw->markup)goto end;
    size_t count=0,total=0;int opf=0;
    if(!write_parts(out,raw->markup,"part",&count,&total,&opf))goto end;
    if(raw->flow&&!write_parts(out,raw->flow->next,"flow",&count,&total,&opf))goto end;
    if(!write_parts(out,raw->resources,"resource",&count,&total,&opf)||opf!=1)goto end;
    result=0;
end: if(raw)mobi_free_rawml(raw);if(m)mobi_free(m);if(out)(*env)->ReleaseStringUTFChars(env,directory,out);if(in)(*env)->ReleaseStringUTFChars(env,file,in);return result;
}
