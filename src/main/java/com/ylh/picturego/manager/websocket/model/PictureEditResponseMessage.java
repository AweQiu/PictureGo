package com.ylh.picturego.manager.websocket.model;

import com.ylh.picturego.model.vo.UserVO;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 图片编辑响应消息
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PictureEditResponseMessage {

    /**
     * 消息类型，例如 "INFO", "ERROR", "ENTER_EDIT", "EXIT_EDIT", "EDIT_ACTION"
     */
    private String type;

    /**
     * 信息
     */
    private String message;

    /**
     * 执行的编辑动作
     */
    private String editAction;

    /**
     * 用户信息
     */
    private UserVO user;

    /**
     * 消息序号（EDIT_ACTION / SYNC_EDIT 使用），同一图片内单调递增，用于客户端去重与排序
     */
    private Integer seq;

    /**
     * 编辑历史（仅 SYNC_EDIT 使用），按执行顺序排列
     */
    private List<PictureEditActionRecord> history;
}
