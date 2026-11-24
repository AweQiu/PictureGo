package com.ylh.picturego.api.aliyunai.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

import java.io.Serializable;

/**
 * 创建扩图任务请求
 */
@Data
@JsonInclude(JsonInclude.Include.NON_NULL)
public class CreateOutPaintingTaskRequest implements Serializable {

    /**
     * 模型名称（万相-通用图像编辑，支持扩图）
     */
    private String model = "wanx2.1-imageedit";

    /**
     * 输入图像信息
     */
    private Input input;

    /**
     * 图像处理参数
     */
    private Parameters parameters;

    @Data
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static class Input {
        /**
         * 图像编辑功能（必选），expand 表示扩图
         */
        private String function = "expand";

        /**
         * 提示词（必选），描述扩图后期望的画面内容
         */
        private String prompt;

        /**
         * 输入图像URL或 Base64 数据（必选）
         */
        @JsonProperty("base_image_url")
        private String baseImageUrl;
    }

    @Data
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static class Parameters {
        /**
         * 向上扩展比例（可选，默认1.0，范围[1.0, 2.0]）
         */
        @JsonProperty("top_scale")
        private Float topScale;

        /**
         * 向下扩展比例（可选，默认1.0，范围[1.0, 2.0]）
         */
        @JsonProperty("bottom_scale")
        private Float bottomScale;

        /**
         * 向左扩展比例（可选，默认1.0，范围[1.0, 2.0]）
         */
        @JsonProperty("left_scale")
        private Float leftScale;

        /**
         * 向右扩展比例（可选，默认1.0，范围[1.0, 2.0]）
         */
        @JsonProperty("right_scale")
        private Float rightScale;

        /**
         * 生成图片数量（可选，范围1~4，默认1）
         */
        private Integer n = 1;

        /**
         * 是否添加水印（可选，默认false）
         */
        private Boolean watermark;
    }
    private static final long serialVersionUID = 1L;
}
