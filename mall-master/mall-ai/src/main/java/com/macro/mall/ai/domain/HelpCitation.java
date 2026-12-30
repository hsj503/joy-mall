package com.macro.mall.ai.domain;

/** 公开文章和引用复用同一份不可变数据。不含关键词、源码路径或模型生成的链接。 */
public record HelpCitation(long id, String title, String content) {}
