package com.ylh.picturego.model.dto.picture;

import lombok.Data;

import java.io.Serializable;

/**
 * 根据图片主色调搜索图片请求
 */
@Data
public class SearchPictureByColorRequest implements Serializable {

    /**
     * 图片主色调（十六进制格式）
     */
    private String picColor;

    /**
     * 空间id
     */
    private Long spaceId;

    private static final long serialVersionUID = 1L;
}
