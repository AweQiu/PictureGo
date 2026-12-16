package com.ylh.picturego.manager.websocket.disruptor;

import com.lmax.disruptor.RingBuffer;
import com.lmax.disruptor.dsl.Disruptor;
import com.ylh.picturego.manager.websocket.model.PictureEditRequestMessage;
import com.ylh.picturego.model.entity.User;
import jakarta.annotation.PreDestroy;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketSession;

/**
 * 图片编辑事件生产者
 */
@Component
@Slf4j
public class PictureEditEventProducer {

    @Resource
    private Disruptor<PictureEditEvent> pictureEditEventDisruptor;

    /**
     * 发布图片编辑事件
     *
     * @param pictureEditRequestMessage 图片编辑请求消息
     * @param session WebSocket会话
     * @param user 用户
     * @param pictureId 图片ID
     */
    public void publishEvent(PictureEditRequestMessage pictureEditRequestMessage, WebSocketSession session, User user, Long pictureId) {
        RingBuffer<PictureEditEvent> ringBuffer = pictureEditEventDisruptor.getRingBuffer();
        // 获取到可以防止事件的位置
        long next = ringBuffer.next();
        try {
            PictureEditEvent pictureEditEvent = ringBuffer.get(next);
            pictureEditEvent.setPictureEditRequestMessage(pictureEditRequestMessage);
            pictureEditEvent.setSession(session);
            pictureEditEvent.setUser(user);
            pictureEditEvent.setPictureId(pictureId);
            pictureEditEvent.setConnectionClosed(false);
            pictureEditEvent.setConnectionOpened(false);
        } finally {
            // 发布事件
            ringBuffer.publish(next);
        }
    }

    /**
     * 发布连接建立事件。
     * 与消息、关闭事件走同一个队列，保证「历史快照 + 增量广播」按顺序处理：
     * 之前处理的编辑动作进入快照，之后处理的编辑动作实时广播给新会话，不重不漏。
     *
     * @param session WebSocket会话
     * @param user 用户
     * @param pictureId 图片ID
     */
    public void publishConnectEvent(WebSocketSession session, User user, Long pictureId) {
        RingBuffer<PictureEditEvent> ringBuffer = pictureEditEventDisruptor.getRingBuffer();
        long next = ringBuffer.next();
        try {
            PictureEditEvent pictureEditEvent = ringBuffer.get(next);
            pictureEditEvent.setPictureEditRequestMessage(null);
            pictureEditEvent.setSession(session);
            pictureEditEvent.setUser(user);
            pictureEditEvent.setPictureId(pictureId);
            pictureEditEvent.setConnectionClosed(false);
            pictureEditEvent.setConnectionOpened(true);
        } finally {
            ringBuffer.publish(next);
        }
    }

    /**
     * 发布连接关闭事件。
     * 与普通消息走同一个队列，保证同一图片的进入/退出/关闭事件按发布顺序处理。
     *
     * @param session WebSocket会话
     * @param user 用户
     * @param pictureId 图片ID
     */
    public void publishCloseEvent(WebSocketSession session, User user, Long pictureId) {
        RingBuffer<PictureEditEvent> ringBuffer = pictureEditEventDisruptor.getRingBuffer();
        long next = ringBuffer.next();
        try {
            PictureEditEvent pictureEditEvent = ringBuffer.get(next);
            pictureEditEvent.setPictureEditRequestMessage(null);
            pictureEditEvent.setSession(session);
            pictureEditEvent.setUser(user);
            pictureEditEvent.setPictureId(pictureId);
            pictureEditEvent.setConnectionClosed(true);
            pictureEditEvent.setConnectionOpened(false);
        } finally {
            ringBuffer.publish(next);
        }
    }

    /**
     * 优雅停机
     */
    @PreDestroy
    public void destroy() {
        pictureEditEventDisruptor.shutdown();
    }
}
