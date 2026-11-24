package com.ylh.picturego.api.aliyunai.model;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 创建扩图任务响应
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class CreateOutPaintingTaskResponse {

    private Output output;

    /**
     * 任务输出信息
     */
    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Output {
        /**
         * 任务ID
         */
        @JsonAlias("task_id")
        private String taskId;

        /**
         * 任务状态
         */
        @JsonAlias("task_status")
        private String taskStatus;
    }

    /**
     * 错误码
     */
    private String code;

    /**
     * 错误信息
     */
    private String message;

    /**
     * 请求ID
     */
    @JsonAlias("request_id")
    private String requestId;
}
