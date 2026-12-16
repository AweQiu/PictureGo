package com.ylh.picturego.manager.websocket.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 图片编辑动作记录（用于协同编辑历史同步）
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PictureEditActionRecord {

    /**
     * 动作序号，同一图片内单调递增
     */
    private Integer seq;

    /**
     * 编辑动作，对应 PictureEditActionEnum 的 value
     */
    private String editAction;

    /**
     * 执行动作的用户 ID
     */
    private String userId;

    /**
     * 执行动作的用户名称（仅用于排查，重放时不需要）
     */
    private String userName;

    /**
     * 动作时间戳（毫秒）
     */
    private Long ts;
}
