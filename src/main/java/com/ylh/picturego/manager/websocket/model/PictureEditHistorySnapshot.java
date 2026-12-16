package com.ylh.picturego.manager.websocket.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 图片协同编辑历史快照（新连接建立时同步给前端）
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PictureEditHistorySnapshot {

    /**
     * 当前最新动作序号；无历史时为 0
     */
    private Integer seq;

    /**
     * 按执行顺序排列的编辑动作记录
     */
    private List<PictureEditActionRecord> history;
}
