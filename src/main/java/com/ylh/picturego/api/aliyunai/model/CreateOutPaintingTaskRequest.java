package com.ylh.picturego.api.aliyunai.model;

import cn.hutool.core.annotation.Alias;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

import java.io.Serializable;

/**
 * 创建扩图任务请求
 */
@Data
public class CreateOutPaintingTaskRequest implements Serializable {

    /**
     * 模型名称
     */
    private String model = "wanx-x-painting";

    /**
     * 输入图像信息
     */
    private Input input;

    /**
     * 图像处理参数
     */
    private Parameters parameters;

    @Data
    public static class Input {
        /**
         * 图像URL（必选）
         */
        @Alias("image_url")
        private String imageUrl;
    }

    @Data
    public static class Parameters {
        /**
         * 逆时针旋转角度（可选，默认0）
         */
        private Integer angle;

        /**
         * 输出图像的宽高比（可选，默认空）
         */
        @Alias("output_ratio")
        private String outputRatio;

        /**
         * x轴缩放比例（可选，默认1.0，范围[1.0, 3.0]）
         */
        @Alias("x_scale")
        @JsonProperty("xScale")
        private Float xScale;

        /**
         * y轴缩放比例（可选，默认1.0，范围[1.0, 3.0]）
         */
        @Alias("y_scale")
        @JsonProperty("yScale")
        private Float yScale;

        /**
         * 上偏移量（可选，默认0）
         */
        @Alias("top_offset")
        private Integer topOffset;

        /**
         * 下偏移量（可选，默认0）
         */
        @Alias("bottom_offset")
        private Integer bottomOffset;
        /**
         * 左偏移量（可选，默认0）
         */
        @Alias("left_offset")
        private Integer leftOffset;

        /**
         * 右偏移量（可选，默认0）
         */
        @Alias("right_offset")
        private Integer rightOffset;

        /**
         * 是否返回最佳质量的图像（可选，默认false）
         * 高质量生成需要更多的时间和token
         */
        @Alias("best_quality")
        private Boolean bestQuality;

        /**
         * 是否限制图像大小（可选，默认true）
         * 单边长度 <= 10000，输出图像大小限制在5MB以下
         * 单边长度 > 10000，输出图像大小限制在10MB以下
         */
        @Alias("limit_image_size")
        private Boolean limitImageSize;

        /**
         * 是否添加水印（可选，默认false）
         */
        @Alias("add_watermark")
        private Boolean addWatermark = false;
    }
    private static final long serialVersionUID = 1L;
}
