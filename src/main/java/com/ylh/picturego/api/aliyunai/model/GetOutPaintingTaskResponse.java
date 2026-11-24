package com.ylh.picturego.api.aliyunai.model;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 获取扩图任务结果响应
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class GetOutPaintingTaskResponse {
    /**
     * 请求ID
     */
    @JsonAlias("request_id")
    private String requestId;

    /**
     * 任务输出信息
     */
    private Output output;

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Output {
        @JsonAlias("task_id")
        private String taskId;

        @JsonAlias("task_status")
        private String taskStatus;

        @JsonAlias("submit_time")
        private String submitTime;

        @JsonAlias("scheduled_time")
        private String scheduledTime;

        @JsonAlias("end_time")
        private String endTime;

        @JsonAlias("output_image_url")
        private String outputImageUrl;

        /**
         * 任务结果列表（万相图像编辑的结果在 results[].url 中）
         */
        private List<Result> results;

        private String code;

        private String message;

        @JsonAlias("task_metrics")
        private TaskMetrics taskMetrics;
    }

    /**
     * 单个任务结果
     */
    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Result {

        /**
         * 生成的图像URL
         */
        private String url;

        private String code;

        private String message;
    }

    /**
     * 表示任务的统计信息
     */
    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class TaskMetrics {

        @JsonAlias("TOTAL")
        private Integer total;

        @JsonAlias("SUCCEEDED")
        private Integer succeeded;

        @JsonAlias("FAILED")
        private Integer failed;
    }
}