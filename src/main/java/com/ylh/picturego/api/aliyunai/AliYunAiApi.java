package com.ylh.picturego.api.aliyunai;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.http.HttpRequest;
import cn.hutool.http.HttpResponse;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ylh.picturego.api.aliyunai.model.CreateOutPaintingTaskRequest;
import com.ylh.picturego.api.aliyunai.model.CreateOutPaintingTaskResponse;
import com.ylh.picturego.api.aliyunai.model.GetOutPaintingTaskResponse;
import com.ylh.picturego.exception.BusinessException;
import com.ylh.picturego.exception.ErrorCode;
import com.ylh.picturego.exception.ThrowUtils;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Slf4j
@Component
public class AliYunAiApi {

    /**
     * 阿里云AI的apiKey
     */
    @Value("${aliYunAI.apiKey}")
    private String apiKey;

    @Resource
    private ObjectMapper objectMapper;

    // 创建任务地址（万相-通用图像编辑，function=expand 为扩图）
    public static final String CREATE_OUT_PAINTING_TASK_URL = "https://dashscope.aliyuncs.com/api/v1/services/aigc/image2image/image-synthesis";

    // 查询任务状态
    public static final String GET_OUT_PAINTING_TASK_URL = "https://dashscope.aliyuncs.com/api/v1/tasks/%s";

    /**
     * 创建任务
     * @param createOutPaintingTaskRequest 创建任务请求
     * @return 创建任务响应
     */
    public CreateOutPaintingTaskResponse createOutPaintingTask(CreateOutPaintingTaskRequest createOutPaintingTaskRequest) {
        ThrowUtils.throwException(createOutPaintingTaskRequest == null, ErrorCode.PARAMS_ERROR, "扩图参数为空");
        String requestBody;
        try {
            requestBody = objectMapper.writeValueAsString(createOutPaintingTaskRequest);
        } catch (Exception e) {
            log.error("扩图参数序列化失败", e);
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "扩图参数序列化失败");
        }
        log.info("创建AI扩图任务，请求体：{}", requestBody);

        HttpRequest httpRequest = HttpRequest.post(CREATE_OUT_PAINTING_TASK_URL)
                .header("Authorization", "Bearer " + apiKey)
                .header("X-DashScope-Async", "enable")  // 必须开启异步处理
                .header("Content-Type", "application/json")
                .body(requestBody);
        try (HttpResponse httpResponse = httpRequest.execute()) {
            String responseBody = httpResponse.body();
            if (!httpResponse.isOk()) {
                log.error("创建扩图任务失败，响应码：{}，响应体：{}", httpResponse.getStatus(), responseBody);
                throw new BusinessException(ErrorCode.OPERATION_ERROR, "AI扩图失败：" + extractErrorMessage(responseBody));
            }
            CreateOutPaintingTaskResponse createOutPaintingTaskResponse = objectMapper.readValue(responseBody, CreateOutPaintingTaskResponse.class);
            if (createOutPaintingTaskResponse.getCode() != null) {
                log.error("创建扩图任务失败，错误码：{}，错误信息：{}", createOutPaintingTaskResponse.getCode(), createOutPaintingTaskResponse.getMessage());
                throw new BusinessException(ErrorCode.OPERATION_ERROR, "AI扩图失败，" + createOutPaintingTaskResponse.getMessage());
            }
            return createOutPaintingTaskResponse;
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            log.error("调用AI扩图接口异常", e);
            throw new BusinessException(ErrorCode.OPERATION_ERROR, "AI扩图失败，请稍后重试");
        }
    }

    /**
     * 查询任务结果
     * @param taskId 任务ID
     * @return 查询任务结果响应
     */
    public GetOutPaintingTaskResponse getOutPaintingTask(String taskId) {
        ThrowUtils.throwException(taskId == null, ErrorCode.PARAMS_ERROR, "任务ID为空");
        String url = String.format(GET_OUT_PAINTING_TASK_URL, taskId);
        try (HttpResponse httpResponse = HttpRequest.get(url)
                .header("Authorization", "Bearer " + apiKey)
                .execute()) {
            String responseBody = httpResponse.body();
            if (!httpResponse.isOk()) {
                log.error("查询扩图任务失败，响应码：{}，响应体：{}", httpResponse.getStatus(), responseBody);
                throw new BusinessException(ErrorCode.OPERATION_ERROR, "获取任务结果失败：" + extractErrorMessage(responseBody));
            }
            GetOutPaintingTaskResponse response = objectMapper.readValue(responseBody, GetOutPaintingTaskResponse.class);
            fillOutputImageUrl(response);
            return response;
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            log.error("查询AI扩图任务异常", e);
            throw new BusinessException(ErrorCode.OPERATION_ERROR, "获取任务结果失败");
        }
    }

    /**
     * 万相图像编辑任务的结果在 output.results[].url 中，这里统一映射到 outputImageUrl
     * @param response 查询任务响应
     */
    private void fillOutputImageUrl(GetOutPaintingTaskResponse response) {
        if (response == null || response.getOutput() == null) {
            return;
        }
        GetOutPaintingTaskResponse.Output output = response.getOutput();
        if (StrUtil.isNotBlank(output.getOutputImageUrl()) || CollUtil.isEmpty(output.getResults())) {
            return;
        }
        output.getResults().stream()
                .filter(result -> result != null && StrUtil.isNotBlank(result.getUrl()))
                .findFirst()
                .ifPresent(result -> output.setOutputImageUrl(result.getUrl()));
    }

    /**
     * 从 DashScope 错误响应中提取 code/message，便于定位问题
     */
    private String extractErrorMessage(String responseBody) {
        if (StrUtil.isBlank(responseBody)) {
            return "服务无响应";
        }
        try {
            JsonNode node = objectMapper.readTree(responseBody);
            String code = node.path("code").asText("");
            String message = node.path("message").asText("");
            return StrUtil.isBlank(code) ? message : code + " - " + message;
        } catch (Exception e) {
            return responseBody;
        }
    }
}
