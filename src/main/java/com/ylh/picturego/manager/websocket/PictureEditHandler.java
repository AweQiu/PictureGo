package com.ylh.picturego.manager.websocket;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.json.JSONUtil;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.module.SimpleModule;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import com.ylh.picturego.manager.websocket.disruptor.PictureEditEventProducer;
import com.ylh.picturego.manager.websocket.model.PictureEditActionEnum;
import com.ylh.picturego.manager.websocket.model.PictureEditMessageTypeEnum;
import com.ylh.picturego.manager.websocket.model.PictureEditRequestMessage;
import com.ylh.picturego.manager.websocket.model.PictureEditResponseMessage;
import com.ylh.picturego.model.entity.User;
import com.ylh.picturego.model.vo.UserVO;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.io.IOException;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 图片编辑 WebSocket 处理器
 */
@Component
@Slf4j
public class PictureEditHandler extends TextWebSocketHandler {

    @Resource
    @Lazy
    private PictureEditEventProducer pictureEditEventProducer;

    // 每张图片的编辑状态，Key：图片ID，Value：正在编辑的用户ID
    private final Map<Long, Long> pictureEditingUsers = new ConcurrentHashMap<>();

    // 每张图片的编辑会话，Key：图片ID，Value：用户会话集合
    private final Map<Long, Set<WebSocketSession>> pictureSessions = new ConcurrentHashMap<>();

    /**
     * 连接建立后调用
     *
     * @param session 会话
     */
    @Override
    public void afterConnectionEstablished(WebSocketSession session) throws Exception {
        super.afterConnectionEstablished(session);
        // 保存会话到集合
        User user = (User) session.getAttributes().get("user");
        Long pictureId = (Long) session.getAttributes().get("pictureId");
        pictureSessions.putIfAbsent(pictureId, ConcurrentHashMap.newKeySet());
        pictureSessions.get(pictureId).add(session);
        // 构造响应，发送加入编辑的消息通知
        PictureEditResponseMessage pictureEditResponseMessage = PictureEditResponseMessage.builder()
                .type(PictureEditMessageTypeEnum.INFO.getValue())
                .message("用户 " + user.getUserName() + " 加入编辑")
                .user(UserVO.objToVo(user))
                .build();
        // 广播消息给所有编辑该图片的用户
        broadcastToPicture(pictureId, pictureEditResponseMessage);
    }

    /**
     * 处理接收到的消息
     *
     * @param session 会话
     * @param message 消息
     */
    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) throws Exception {
        super.handleTextMessage(session, message);
        // 获取消息内容并转换
        PictureEditRequestMessage pictureEditRequestMessage = JSONUtil.toBean(message.getPayload(), PictureEditRequestMessage.class);
        PictureEditMessageTypeEnum messageType = PictureEditMessageTypeEnum.getEnumByValue(pictureEditRequestMessage.getType());
        // 从 Session 属性中获取公共参数
        User user = (User) session.getAttributes().get("user");
        Long pictureId = (Long) session.getAttributes().get("pictureId");
        // 根据消息类型进行处理（生产消息到 Disruptor 环形队列中）
        pictureEditEventProducer.publishEvent(pictureEditRequestMessage, session, user, pictureId);
    }

    /**
     * 连接关闭后调用
     *
     * @param session 会话
     * @param status  状态
     */
    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) throws Exception {
        super.afterConnectionClosed(session, status);
        // 从 Session 属性中获取公共参数
        User user = (User) session.getAttributes().get("user");
        Long pictureId = (Long) session.getAttributes().get("pictureId");
        // 移除当前用户的编辑状态
        handleExitEditMessage(null, session, user, pictureId);
        // 移除当前会话
        Set<WebSocketSession> sessionSet = pictureSessions.get(pictureId);
        if (sessionSet != null) {
            sessionSet.remove(session);
            if (sessionSet.isEmpty()) {
                pictureSessions.remove(pictureId);
            }
        }
        // 构造响应
        PictureEditResponseMessage pictureEditResponseMessage = PictureEditResponseMessage.builder()
                .type(PictureEditMessageTypeEnum.EXIT_EDIT.getValue())
                .message("用户 " + user.getUserName() + " 退出编辑")
                .user(UserVO.objToVo(user))
                .build();
        // 广播消息给所有编辑该图片的用户
        broadcastToPicture(pictureId, pictureEditResponseMessage);
    }

    /**
     * 处理进入编辑消息
     *
     * @param pictureEditRequestMessage 消息
     * @param session                   会话
     * @param user                      用户
     * @param pictureId                 图片ID
     */
    public void handleEnterEditMessage(PictureEditRequestMessage pictureEditRequestMessage, WebSocketSession session, User user, Long pictureId) throws IOException {
        // 没有用户正在编辑该图片
        if (!pictureEditingUsers.containsKey(pictureId)) {
            // 设置用户正在编辑该图片
            pictureEditingUsers.put(pictureId, user.getId());
            // 构造响应，发送进入编辑的消息通知
            PictureEditResponseMessage pictureEditResponseMessage = PictureEditResponseMessage.builder()
                    .type(PictureEditMessageTypeEnum.ENTER_EDIT.getValue())
                    .message("用户 " + user.getUserName() + " 开始编辑")
                    .user(UserVO.objToVo(user))
                    .build();
            // 广播消息给所有编辑该图片的用户
            broadcastToPicture(pictureId, pictureEditResponseMessage);
        }
    }

    /**
     * 处理编辑动作消息
     *
     * @param pictureEditRequestMessage 消息
     * @param session                   会话
     * @param user                      用户
     * @param pictureId                 图片ID
     */
    public void handleEditActionMessage(PictureEditRequestMessage pictureEditRequestMessage, WebSocketSession session, User user, Long pictureId) throws IOException {
        // 获取当前图片的编辑状态信息
        Long editingUserId = pictureEditingUsers.get(pictureId);
        String editAction = pictureEditRequestMessage.getEditAction();
        PictureEditActionEnum editActionType = PictureEditActionEnum.getEnumByValue(editAction);
        if (editActionType == null) {
            log.error("无效的编辑动作：{}", editAction);
            return;
        }
        // 确认是当前编辑者
        if (editingUserId != null && editingUserId.equals(user.getId())) {
            // 构造发送通知消息
            PictureEditResponseMessage pictureEditResponseMessage = PictureEditResponseMessage.builder()
                    .type(PictureEditMessageTypeEnum.EDIT_ACTION.getValue())
                    .message("用户 " + user.getUserName() + " 执行了 " + editActionType.getText() + " 操作")
                    .editAction(editAction)
                    .user(UserVO.objToVo(user))
                    .build();
            // 广播消息给所有编辑该图片的用户（除当前正在编辑的会话外，防止重复发送编辑消息）
            broadcastToPicture(pictureId, pictureEditResponseMessage, session);
        }
    }

    /**
     * 处理退出编辑消息
     *
     * @param pictureEditRequestMessage 消息
     * @param session                   会话
     * @param user                      用户
     * @param pictureId                 图片ID
     */
    public void handleExitEditMessage(PictureEditRequestMessage pictureEditRequestMessage, WebSocketSession session, User user, Long pictureId) throws IOException {
        // 确认是当前编辑者
        Long editingUserId = pictureEditingUsers.get(pictureId);
        if (editingUserId != null && editingUserId.equals(user.getId())) {
            // 移除用户正在编辑该图片
            pictureEditingUsers.remove(pictureId);
            // 构造响应，发送退出编辑的消息通知
            PictureEditResponseMessage pictureEditResponseMessage = PictureEditResponseMessage.builder()
                    .type(PictureEditMessageTypeEnum.EXIT_EDIT.getValue())
                    .message("用户 " + user.getUserName() + " 退出编辑")
                    .user(UserVO.objToVo(user))
                    .build();
            // 广播消息给所有编辑该图片的用户
            broadcastToPicture(pictureId, pictureEditResponseMessage);
        }
    }

    /**
     * 广播消息给所有编辑该图片的用户
     *
     * @param pictureId                  图片ID
     * @param pictureEditResponseMessage 消息
     */
    private void broadcastToPicture(Long pictureId, PictureEditResponseMessage pictureEditResponseMessage, WebSocketSession excludeSession) throws IOException {
        Set<WebSocketSession> sessionSet = pictureSessions.get(pictureId);
        if (CollUtil.isNotEmpty(sessionSet)) {
            ObjectMapper objectMapper = new ObjectMapper();
            // 配置序列化，将Long转化为String，防止精度丢失
            SimpleModule module = new SimpleModule();
            module.addSerializer(Long.class, ToStringSerializer.instance);
            module.addSerializer(Long.TYPE, ToStringSerializer.instance);
            objectMapper.registerModule(module);
            // 将消息转换为 JSON 字符串
            String message = objectMapper.writeValueAsString(pictureEditResponseMessage);
            TextMessage textMessage = new TextMessage(message);
            for (WebSocketSession session : sessionSet) {
                if (session.equals(excludeSession)) {
                    continue;
                }
                if (session.isOpen()) {
                    session.sendMessage(textMessage);
                }
            }
        }
    }

    /**
     * 广播消息给所有编辑该图片的用户（排除指定Session）
     *
     * @param pictureId                  图片ID
     * @param pictureEditResponseMessage 消息
     */
    public void broadcastToPicture(Long pictureId, PictureEditResponseMessage pictureEditResponseMessage) throws IOException {
        broadcastToPicture(pictureId, pictureEditResponseMessage, null);
    }
}
