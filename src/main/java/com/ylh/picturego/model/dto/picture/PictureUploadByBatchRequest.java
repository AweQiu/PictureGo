package com.ylh.picturego.model.dto.picture;

import lombok.Data;

import java.io.Serializable;
import java.util.List;

/**
 * 批量上传图片请求
 */
@Data
public class PictureUploadByBatchRequest implements Serializable {

    /**
     * 搜索内容
     */
    private String searchText;

    /**
     * 搜索数量
     */
    private Integer count = 10;

    /**
     * 起始下标（从 0 开始，0 表示从第一张图片开始）
     */
    private Integer startIndex = 0;

    /**
     * 名称前缀
     */
    private String namePrefix;

    /**
     * 批量设置的图片分类（选填）
     */
    private String category;

    /**
     * 批量设置的图片标签（选填）
     */
    private List<String> tags;

    /**
     * 指定要上传的图片 URL 列表（预览后确认上传时传入）
     */
    private List<String> urlList;

    private static final long serialVersionUID = 1L;
}
