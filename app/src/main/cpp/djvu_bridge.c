/* Optional native adapter. Only the main data stream is provided; external components are refused. */
#include <jni.h>
#include <ddjvuapi.h>
#include <stdio.h>
#include <stdlib.h>
#include <stdint.h>
#include <time.h>
#include <unistd.h>
#include <sys/stat.h>
#include "native_limits.h"
#define JNI_FN(n) Java_org_calibreport_probe_NativeFormats_##n
#define MAX_SIDE 2400
/* Only present in our generated, restricted DjVuLibre build. */
extern ddjvu_document_t *shuheng_ddjvu_document_create_disk(ddjvu_context_t *, const char *);
struct session {ddjvu_context_t *ctx;ddjvu_document_t *doc;int pages;int external;};
static void release(struct session *s){if(!s)return;if(s->doc)ddjvu_document_release(s->doc);if(s->ctx)ddjvu_context_release(s->ctx);free(s);}
static int64_t now(void){struct timespec t;clock_gettime(CLOCK_MONOTONIC,&t);return (int64_t)t.tv_sec*1000+t.tv_nsec/1000000;}
static int poll_messages(struct session *s){const ddjvu_message_t *m;while((m=ddjvu_message_peek(s->ctx))){if(m->m_any.tag==DDJVU_NEWSTREAM&&m->m_newstream.streamid!=0){ddjvu_stream_close(s->doc,m->m_newstream.streamid,1);s->external=1;}ddjvu_message_pop(s->ctx);}return !s->external;}
static int wait_job(struct session *s,ddjvu_job_t *job){int64_t end=now()+30000;while(ddjvu_job_status(job)<DDJVU_JOB_OK){if(!poll_messages(s)||now()>=end){ddjvu_job_stop(job);return 0;}usleep(10000);}return poll_messages(s)&&ddjvu_job_status(job)==DDJVU_JOB_OK;}
JNIEXPORT jlong JNICALL JNI_FN(openDjvu)(JNIEnv *e,jclass c,jstring file){
    (void)c;if(!file)return 0;
    struct session *s=calloc(1,sizeof(*s));if(!s)return 0;
    const char *path=(*e)->GetStringUTFChars(e,file,NULL);if(!path){release(s);return 0;}
    FILE *in=fopen(path,"rb");struct stat st;
    if(!in||fstat(fileno(in),&st)!=0||!S_ISREG(st.st_mode)||st.st_size<=0||(uint64_t)st.st_size>SHUHENG_DJVU_FILE){
        if(in)fclose(in);(*e)->ReleaseStringUTFChars(e,file,path);release(s);return 0;
    }
    s->ctx=ddjvu_context_create("shuheng");if(!s->ctx){fclose(in);(*e)->ReleaseStringUTFChars(e,file,path);release(s);return 0;}
    ddjvu_cache_set_size(s->ctx,16*1024*1024);
    int ok=1;
    if((uint64_t)st.st_size>SHUHENG_DJVU_STREAM_FILE){
        // The bundled build replaces the filename constructor's unrestricted file mode
        // with a disk-backed main stream and a synthetic document URL. External streams
        // still go through poll_messages and are refused. Keep the private source on disk.
        s->doc=shuheng_ddjvu_document_create_disk(s->ctx,path);
        fclose(in);
    }else{
        s->doc=ddjvu_document_create(s->ctx,NULL,0);
        if(s->doc){
            char buf[65536];size_t n,total=0;
            while((n=fread(buf,1,sizeof(buf),in))){
                if(n>SHUHENG_DJVU_STREAM_FILE-total||!poll_messages(s)){ok=0;break;}
                total+=n;ddjvu_stream_write(s->doc,0,buf,(unsigned long)n);
            }
            if(ferror(in)||total!=(uint64_t)st.st_size)ok=0;
            ddjvu_stream_close(s->doc,0,!ok);
        }
        fclose(in);
    }
    (*e)->ReleaseStringUTFChars(e,file,path);
    if(!s->doc||!ok||!wait_job(s,ddjvu_document_job(s->doc))){release(s);return 0;}
    ddjvu_document_type_t type=ddjvu_document_get_type(s->doc);
    if(type!=DDJVU_DOCTYPE_SINGLEPAGE&&type!=DDJVU_DOCTYPE_BUNDLED){release(s);return 0;}
    s->pages=ddjvu_document_get_pagenum(s->doc);if(s->pages<1||s->pages>20000){release(s);return 0;}
    return (jlong)(intptr_t)s;
}
JNIEXPORT jint JNICALL JNI_FN(djvuCount)(JNIEnv *e,jclass c,jlong h){(void)e;(void)c;struct session *s=(void*)(intptr_t)h;return s?s->pages:0;}
static int get_size(struct session *s,int page,int *w,int *h){
    if(!s||s->external||page<0||page>=s->pages)return 0;
    ddjvu_pageinfo_t info={0};ddjvu_status_t st;int64_t end=now()+30000;
    while((st=ddjvu_document_get_pageinfo(s->doc,page,&info))<DDJVU_JOB_OK){
        if(!poll_messages(s)||now()>=end)return 0;usleep(10000);
    }
    if(st!=DDJVU_JOB_OK||!poll_messages(s)||info.width<1||info.height<1||info.width>100000||info.height>100000||(uint64_t)info.width*info.height>120000000u)return 0;
    int swap=info.rotation%2!=0;*w=swap?info.height:info.width;*h=swap?info.width:info.height;return 1;
}
JNIEXPORT jintArray JNICALL JNI_FN(djvuSize)(JNIEnv *e,jclass c,jlong h,jint page){
    (void)c;struct session *s=(void*)(intptr_t)h;int w,height;if(!get_size(s,page,&w,&height))return NULL;
    jint a[2]={w,height};jintArray r=(*e)->NewIntArray(e,2);if(r)(*e)->SetIntArrayRegion(e,r,0,2,a);return r;
}
JNIEXPORT jintArray JNICALL JNI_FN(djvuRender)(JNIEnv *e,jclass c,jlong h,jint index,jint w,jint height){(void)c;struct session *s=(void*)(intptr_t)h;if(!s||index<0||index>=s->pages||w<1||height<1||w>MAX_SIDE||height>MAX_SIDE)return NULL;int expected_w,expected_h;if(!get_size(s,index,&expected_w,&expected_h))return NULL;ddjvu_page_t *p=ddjvu_page_create_by_pageno(s->doc,index);if(!p)return NULL;jintArray arr=NULL;unsigned char *rgb=NULL;jint *row=NULL;ddjvu_format_t *fmt=NULL;
    if(!wait_job(s,ddjvu_page_job(p)))goto done;int pw=ddjvu_page_get_width(p),ph=ddjvu_page_get_height(p);if(pw<1||ph<1||pw>100000||ph>100000||(uint64_t)pw*ph>120000000u)goto done;
    size_t len=(size_t)w*height;rgb=malloc(len*3);row=malloc((size_t)w*sizeof(jint));fmt=ddjvu_format_create(DDJVU_FORMAT_RGB24,0,NULL);if(!rgb||!row||!fmt)goto done;ddjvu_format_set_row_order(fmt,1);ddjvu_format_set_y_direction(fmt,1);ddjvu_rect_t rect={0,0,(unsigned)w,(unsigned)height};if(!ddjvu_page_render(p,DDJVU_RENDER_COLOR,&rect,&rect,fmt,(unsigned long)w*3,(char*)rgb))goto done;
    arr=(*e)->NewIntArray(e,(jsize)len);if(!arr)goto done;for(int y=0;y<height;y++){for(int x=0;x<w;x++){unsigned char *v=rgb+((size_t)y*w+x)*3;row[x]=(jint)(0xff000000u|((uint32_t)v[0]<<16)|((uint32_t)v[1]<<8)|v[2]);}(*e)->SetIntArrayRegion(e,arr,y*w,w,row);if((*e)->ExceptionCheck(e)){arr=NULL;break;}}
done: if(fmt)ddjvu_format_release(fmt);free(row);free(rgb);ddjvu_page_release(p);if(!poll_messages(s))return NULL;return arr;}
JNIEXPORT void JNICALL JNI_FN(closeDjvu)(JNIEnv *e,jclass c,jlong h){(void)e;(void)c;release((void*)(intptr_t)h);}
