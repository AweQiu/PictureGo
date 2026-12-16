package com.ylh.picturego.manager.websocket.disruptor;

import com.ylh.picturego.manager.websocket.model.PictureEditRequestMessage;
import com.ylh.picturego.model.entity.User;
import lombok.Data;
import org.springframework.web.socket.WebSocketSession;

/**
 * 图片编辑事件
 */
@Data
public class PictureEditEvent {

    /**
     * 图片编辑请求消息（连接关闭事件时为 null）
     */
    private PictureEditRequestMessage pictureEditRequestMessage;

    /**
     * WebSocket会话
     */
    private WebSocketSession session;

    /**
     * 当前用户
     */
    private User user;

    /**
     * 图片ID
     */
    private Long pictureId;

    /**
     * 是否为连接关闭事件
     */
    private boolean connectionClosed;

    /**
     * 是否为连接建立事件（由 Disruptor 队列顺序处理，保证历史快照与增量广播不乱序）
     */
    private boolean connectionOpened;
}
