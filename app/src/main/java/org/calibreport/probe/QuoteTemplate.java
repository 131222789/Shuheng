package org.calibreport.probe;

import java.util.*;
import java.util.function.UnaryOperator;

/** Compiled, non-recursive plain-text template. Literal braces use {{ and }}. */
final class QuoteTemplate {
    static final int MAX_TEMPLATE=8192;
    static final String DEFAULT="{引文正文}\n{出处}\n引文集：{引文集}\n备注：{备注}";
    static final List<String> FIELDS=Collections.unmodifiableList(Arrays.asList("引文正文","出处","书名","作者","出版社","出版日期","文种","格式","章节","章节路径","正文偏移","书籍标识","引文集","备注","前文","后文","序号"));
    private static final class Part {
        final String value;final boolean field;
        Part(String value,boolean field){this.value=value;this.field=field;}
    }
    private final List<Part> parts;
    private QuoteTemplate(List<Part> parts){this.parts=parts;}
    static QuoteTemplate compile(String template){
        if(template==null||template.length()>MAX_TEMPLATE)throw new IllegalArgumentException("模板缺失或过长");
        List<Part> parts=new ArrayList<>();StringBuilder literal=new StringBuilder();boolean hasText=false;
        for(int i=0;i<template.length();){char c=template.charAt(i++);
            if(Character.isHighSurrogate(c)){if(i>=template.length()||!Character.isLowSurrogate(template.charAt(i)))throw new IllegalArgumentException("模板含有不完整字符");literal.append(c).append(template.charAt(i++));continue;}
            if(Character.isLowSurrogate(c))throw new IllegalArgumentException("模板含有不完整字符");
            if(c=='{'||c=='}'){
                if(i<template.length()&&template.charAt(i)==c){literal.append(c);i++;continue;}
                if(c=='}')throw new IllegalArgumentException("模板存在未配对的右花括号");
                int end=template.indexOf('}',i);if(end<0)throw new IllegalArgumentException("模板存在未闭合的字段");
                String field=template.substring(i,end);if(!FIELDS.contains(field))throw new IllegalArgumentException("未知字段："+field);
                if(literal.length()>0){parts.add(new Part(literal.toString(),false));literal.setLength(0);}
                parts.add(new Part(field,true));hasText|=field.equals("引文正文");i=end+1;
            }else literal.append(c);
        }
        if(literal.length()>0)parts.add(new Part(literal.toString(),false));
        if(!hasText)throw new IllegalArgumentException("模板必须包含 {引文正文}");
        return new QuoteTemplate(parts);
    }
    String render(QuoteStore.Quote q,long index,UnaryOperator<String> escape){
        StringBuilder out=new StringBuilder();for(Part part:parts){if(!part.field){out.append(part.value);continue;}out.append(escape.apply(value(q,index,part.value)));}return out.toString();
    }
    private static String value(QuoteStore.Quote q,long index,String field){
        switch(field){
            case "引文正文":return q.text;
            case "出处":return q.citation().substring(q.text.length()+1);
            case "书名":return q.title;
            case "作者":return q.author;
            case "出版社":return q.publisher;
            case "出版日期":return q.date;
            case "文种":return q.language;
            case "格式":return q.format;
            case "章节":return q.chapterTitle.isEmpty()?q.chapter:q.chapterTitle;
            case "章节路径":return q.chapter;
            case "正文偏移":return Integer.toString(q.start);
            case "书籍标识":return q.book;
            case "引文集":return q.groupLabel();
            case "备注":return q.note;
            case "前文":return q.before;
            case "后文":return q.after;
            case "序号":return Long.toString(index);
            default:throw new IllegalArgumentException("未知字段");
        }
    }
}
