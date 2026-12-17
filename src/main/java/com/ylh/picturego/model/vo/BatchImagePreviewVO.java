package com.ylh.picturego.model.vo;

import lombok.Data;

import java.io.Serializable;

/**
 * 批量抓取图片预览结果
 */
@Data
public class BatchImagePreviewVO implements Serializable {

    /**
     * 在搜索结果中的下标（从 0 开始）
     */
    private Integer index;

    /**
     * 原图链接（用于确认上传）
     */
    private String url;

    /**
     * 缩略图链接（用于预览展示）
     */
    private String thumbUrl;

    private static final long serialVersionUID = 1L;
}
