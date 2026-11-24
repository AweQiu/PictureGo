package com.ylh.picturego.model.dto.picture;

import lombok.Data;

import java.io.Serializable;

/**
 * AI 扩图参数（前端传入）
 */
@Data
public class PictureOutPaintingParameters implements Serializable {

    /**
     * 横向缩放倍数（范围[1.0, 2.0]，为空时默认 1.5）
     */
    private Float xScale;

    /**
     * 纵向缩放倍数（范围[1.0, 2.0]，为空时默认 1.5）
     */
    private Float yScale;

    private static final long serialVersionUID = 1L;
}
