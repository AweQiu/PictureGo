package com.ylh.picturego.utils;

import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONUtil;
import lombok.extern.slf4j.Slf4j;

import java.util.Collections;
import java.util.List;

/**
 * 标签工具类
 */
@Slf4j
public class TagUtils {

    private TagUtils() {
    }

    /**
     * 安全解析数据库中的标签字符串
     * <p>
     * 正常数据为 JSON 数组（如 ["热门","搞笑"]）；历史脏数据（字符串 "null"、普通文本、逗号分隔）
     * 做兼容处理，无法解析时返回空列表，避免单条脏数据导致整个接口异常
     *
     * @param tags 数据库存储的标签字符串
     * @return 标签列表，永不为 null
     */
    public static List<String> parseTags(String tags) {
        if (StrUtil.isBlank(tags)) {
            return Collections.emptyList();
        }
        String text = tags.trim();
        // MySQL NULL 与 JSONUtil.toJsonStr(null) 产生的字符串 "null" 均视为无标签
        if ("null".equalsIgnoreCase(text)) {
            log.warn("标签数据为字符串 \"null\"，已忽略：{}", tags);
            return Collections.emptyList();
        }
        // 正常情况：JSON 数组
        try {
            if (JSONUtil.isTypeJSONArray(text)) {
                return JSONUtil.toList(text, String.class).stream()
                        .filter(StrUtil::isNotBlank)
                        .toList();
            }
        } catch (Exception e) {
            log.warn("标签JSON解析失败，将按普通文本兼容处理：{}", text, e);
        }
        // 兼容历史脏数据：普通文本或逗号分隔的标签
        log.warn("标签数据不是合法的JSON数组，按逗号分隔解析：{}", text);
        return StrUtil.splitTrim(text, ',');
    }
}
