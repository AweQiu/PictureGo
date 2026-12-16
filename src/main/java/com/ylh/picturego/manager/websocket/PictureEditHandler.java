package com.ylh.picturego.manager.websocket;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.json.JSONUtil;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.module.SimpleModule;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import com.ylh.picturego.manager.websocket.disruptor.PictureEditEventProducer;
import com.ylh.picturego.manager.websocket.model.PictureEditActionEnum;
import com.ylh.picturego.manager.websocket.model.PictureEditHistorySnapshot;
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
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 图片编辑 WebSocket 处理器
 */
@Component
@Slf4j
public class PictureEditHandler extends TextWebSocketHandler {

    private static final ObjectMapper OBJECT_MAPPER = createObjectMapper();

    @Resource
    @Lazy
    private PictureEditEventProducer pictureEditEventProducer;

    @Resource
    private PictureEditHistoryService pictureEditHistoryService;

    // 每张图片的编辑状态，Key：图片ID，Value：正在编辑的会话（用户ID + 会话ID）
    private final Map<Long, EditorSession> pictureEditingUsers = new ConcurrentHashMap<>();

    // 每张图片的编辑会话，Key：图片ID，Value：用户会话集合
    private final Map<Long, Set<WebSocketSession>> pictureSessions = new ConcurrentHashMap<>();

    /**
     * 当前编辑锁的持有者：用户 + 具体会话
     */
    private record EditorSession(Long userId, String sessionId, UserVO user) {
    }

    private static ObjectMapper createObjectMapper() {
        ObjectMapper objectMapper = new ObjectMapper();
        // 配置序列化，将Long转化为String，防止精度丢失
        SimpleModule module = new SimpleModule();
        module.addSerializer(Long.class, ToStringSerializer.instance);
        module.addSerializer(Long.TYPE, ToStringSerializer.instance);
        objectMapper.registerModule(module);
        return objectMapper;
    }

    /**
     * 连接建立后调用
     *
     * @param session 会话
     */
    @Override
    public void afterConnectionEstablished(WebSocketSession session) throws Exception {
        super.afterConnectionEstablished(session);
        // 连接建立也通过 Disruptor 队列顺序处理，保证新会话「历史快照 + 后续增量」不重不漏
        User user = (User) session.getAttributes().get("user");
        Long pictureId = (Long) session.getAttributes().get("pictureId");
        if (user == null || pictureId == null) {
            return;
        }
        pictureEditEventProducer.publishConnectEvent(session, user, pictureId);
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
        // 从 Session 属性中获取公共参数
        User user = (User) session.getAttributes().get("user");
        Long pictureId = (Long) session.getAttributes().get("pictureId");
        if (user == null || pictureId == null) {
            return;
        }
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
        if (user == null || pictureId == null) {
            return;
        }
        // 通过队列投递关闭事件（会话移除、编辑锁释放、历史清理都在队列中按顺序处理，避免与连接建立事件竞态）
        pictureEditEventProducer.publishCloseEvent(session, user, pictureId);
    }

    /**
     * 处理连接建立事件：同步编辑历史、登记会话、补发当前编辑者并广播加入
     * <p>
     * 由 Disruptor 单消费线程顺序调用：在此之前处理的编辑动作已在 Redis 历史中，会随 SYNC_EDIT 一次性下发；
     * 在此之后处理的编辑动作会实时广播。新会话到达顺序固定为 SYNC_EDIT ->（可选）ENTER_EDIT -> INFO。
     *
     * @param session   会话
     * @param user      用户
     * @param pictureId 图片ID
     */
    public void handleConnectionOpenedMessage(WebSocketSession session, User user, Long pictureId) throws IOException {
        if (session == null || !session.isOpen() || user == null || pictureId == null) {
            return;
        }
        // 清理已失效的编辑者，避免陈旧锁阻塞进入
        EditorSession activeEditor = getActiveEditor(pictureId);
        // 登记会话
        addSession(pictureId, session);
        // 发送编辑历史快照
        PictureEditHistorySnapshot snapshot = pictureEditHistoryService.getHistory(pictureId);
        sendToSession(pictureId, session, PictureEditResponseMessage.builder()
                .type(PictureEditMessageTypeEnum.SYNC_EDIT.getValue())
                .message("同步编辑历史")
                .seq(snapshot.getSeq())
                .history(snapshot.getHistory())
                .build());
        // 同步当前编辑状态
        if (activeEditor != null && isSessionTracked(pictureId, session)) {
            sendToSession(pictureId, session, PictureEditResponseMessage.builder()
                    .type(PictureEditMessageTypeEnum.ENTER_EDIT.getValue())
                    .message("用户 " + activeEditor.user().getUserName() + " 正在编辑")
                    .user(activeEditor.user())
                    .build());
        }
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
     * 处理进入编辑消息
     *
     * @param pictureEditRequestMessage 消息
     * @param session 会话
     * @param user 用户
     * @param pictureId 图片ID
     */
    public void handleEnterEditMessage(PictureEditRequestMessage pictureEditRequestMessage, WebSocketSession session, User user, Long pictureId) throws IOException {
        if (!isSessionTracked(pictureId, session)) {
            return;
        }
        // 先清理失效的编辑者，避免陈旧锁阻塞进入
        getActiveEditor(pictureId);
        // 进入编辑视为活跃，延长编辑历史存活时间
        pictureEditHistoryService.touch(pictureId);
        EditorSession requested = new EditorSession(user.getId(), session.getId(), UserVO.objToVo(user));
        AtomicBoolean granted = new AtomicBoolean(false);
        pictureEditingUsers.compute(pictureId, (pid, existing) -> {
            if (existing != null && isEditorSessionAlive(pid, existing)
                    && !existing.userId().equals(user.getId())) {
                return existing;
            }
            granted.set(true);
            return requested;
        });
        if (granted.get()) {
            // 构造响应，发送进入编辑的消息通知
            PictureEditResponseMessage pictureEditResponseMessage = PictureEditResponseMessage.builder()
                    .type(PictureEditMessageTypeEnum.ENTER_EDIT.getValue())
                    .message("用户 " + user.getUserName() + " 开始编辑")
                    .user(requested.user())
                    .build();
            // 广播消息给所有编辑该图片的用户
            broadcastToPicture(pictureId, pictureEditResponseMessage);
        } else {
            // 被其他用户占用：把当前编辑者信息回给请求者，前端据此显示「正在被他人编辑」
            EditorSession current = pictureEditingUsers.get(pictureId);
            if (current != null) {
                sendToSession(pictureId, session, PictureEditResponseMessage.builder()
                        .type(PictureEditMessageTypeEnum.ENTER_EDIT.getValue())
                        .message("用户 " + current.user().getUserName() + " 正在编辑")
                        .user(current.user())
                        .build());
            }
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
        // 确认是当前编辑者（必须持有锁的同一个会话）
        EditorSession editor = pictureEditingUsers.get(pictureId);
        if (editor == null || !editor.sessionId().equals(session.getId())) {
            return;
        }
        String editAction = pictureEditRequestMessage.getEditAction();
        PictureEditActionEnum editActionType = PictureEditActionEnum.getEnumByValue(editAction);
        if (editActionType == null) {
            log.error("无效的编辑动作：{}", editAction);
            return;
        }
        // 记录编辑历史（RESET 会清空历史并保留自增序号）；Redis 异常时降级为无历史，不阻断广播
        Integer seq = pictureEditHistoryService.append(pictureId, editActionType, user);
        // 构造发送通知消息
        PictureEditResponseMessage pictureEditResponseMessage = PictureEditResponseMessage.builder()
                .type(PictureEditMessageTypeEnum.EDIT_ACTION.getValue())
                .message("用户 " + user.getUserName() + " 执行了 " + editActionType.getText() + " 操作")
                .editAction(editAction)
                .user(UserVO.objToVo(user))
                .seq(seq)
                .build();
        // 广播消息给所有编辑该图片的用户（除当前正在编辑的会话外，防止重复发送编辑消息）
        broadcastToPicture(pictureId, pictureEditResponseMessage, session);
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
        AtomicReference<EditorSession> removed = new AtomicReference<>();
        pictureEditingUsers.computeIfPresent(pictureId, (pid, editor) -> {
            if (editor.sessionId().equals(session.getId())) {
                removed.set(editor);
                return null;
            }
            return editor;
        });
        EditorSession exited = removed.get();
        if (exited != null) {
            // 构造响应，发送退出编辑的消息通知
            broadcastExitEdit(pictureId, exited.user());
            // 退出编辑不清空历史：窗口未关时后续进入者仍可续接；同时延长历史存活时间
            pictureEditHistoryService.touch(pictureId);
        }
    }

    /**
     * 处理连接关闭事件（由 Disruptor 队列顺序调用，只释放该会话持有的编辑锁）
     *
     * @param session   会话
     * @param user      用户
     * @param pictureId 图片ID
     */
    public void handleConnectionClosedMessage(WebSocketSession session, User user, Long pictureId) throws IOException {
        // 会话移除放在队列中处理，保证连接建立/关闭事件按顺序生效
        removeSession(pictureId, session);
        handleExitEditMessage(null, session, user, pictureId);
        // 最后一个编辑会话关闭：未保存的编辑历史作废，下次打开从原图开始
        if (!hasSessions(pictureId)) {
            pictureEditHistoryService.clear(pictureId);
        }
    }

    /**
     * 向指定会话发送错误提示
     *
     * @param session 会话
     * @param user    用户
     * @param message 错误信息
     */
    public void sendErrorMessage(WebSocketSession session, User user, String message) {
        if (session == null || !session.isOpen() || user == null) {
            return;
        }
        Long pictureId = (Long) session.getAttributes().get("pictureId");
        sendToSession(pictureId, session, PictureEditResponseMessage.builder()
                .type(PictureEditMessageTypeEnum.ERROR.getValue())
                .message(message)
                .user(UserVO.objToVo(user))
                .build());
    }

    /**
     * 获取仍然有效的编辑者，若锁持有者会话已失效则清理并广播退出
     */
    private EditorSession getActiveEditor(Long pictureId) {
        AtomicReference<EditorSession> staleReference = new AtomicReference<>();
        EditorSession active = pictureEditingUsers.compute(pictureId, (pid, current) -> {
            if (current == null) {
                return null;
            }
            if (isEditorSessionAlive(pid, current)) {
                return current;
            }
            staleReference.set(current);
            return null;
        });
        EditorSession stale = staleReference.get();
        if (stale != null) {
            log.info("清理失效的编辑者，pictureId={}, userId={}, sessionId={}",
                    pictureId, stale.userId(), stale.sessionId());
            broadcastExitEdit(pictureId, stale.user());
        }
        return active;
    }

    /**
     * 判断持有编辑锁的会话是否仍然在线
     */
    private boolean isEditorSessionAlive(Long pictureId, EditorSession editor) {
        Set<WebSocketSession> sessionSet = pictureSessions.get(pictureId);
        if (sessionSet == null) {
            return false;
        }
        for (WebSocketSession session : sessionSet) {
            if (session.getId().equals(editor.sessionId())) {
                return session.isOpen();
            }
        }
        return false;
    }

    /**
     * 判断会话是否已登记且仍处于打开状态
     */
    private boolean isSessionTracked(Long pictureId, WebSocketSession session) {
        if (session == null || !session.isOpen()) {
            return false;
        }
        Set<WebSocketSession> sessionSet = pictureSessions.get(pictureId);
        return sessionSet != null && sessionSet.contains(session);
    }

    /**
     * 是否仍有编辑该图片的在线会话
     */
    private boolean hasSessions(Long pictureId) {
        return CollUtil.isNotEmpty(pictureSessions.get(pictureId));
    }

    /**
     * 广播退出编辑消息（失败只记录日志，不影响调用方）
     */
    private void broadcastExitEdit(Long pictureId, UserVO user) {
        try {
            PictureEditResponseMessage pictureEditResponseMessage = PictureEditResponseMessage.builder()
                    .type(PictureEditMessageTypeEnum.EXIT_EDIT.getValue())
                    .message("用户 " + user.getUserName() + " 退出编辑")
                    .user(user)
                    .build();
            broadcastToPicture(pictureId, pictureEditResponseMessage, null);
        } catch (IOException e) {
            log.warn("广播退出编辑消息失败，pictureId={}", pictureId, e);
        }
    }

    /**
     * 登记会话（原子操作，避免与会话清理产生竞态）
     */
    private void addSession(Long pictureId, WebSocketSession session) {
        pictureSessions.compute(pictureId, (pid, sessionSet) -> {
            Set<WebSocketSession> target = sessionSet == null ? ConcurrentHashMap.<WebSocketSession>newKeySet() : sessionSet;
            target.add(session);
            return target;
        });
    }

    /**
     * 移除会话；集合为空时一并移除图片对应的条目
     */
    private void removeSession(Long pictureId, WebSocketSession session) {
        pictureSessions.computeIfPresent(pictureId, (pid, sessionSet) -> {
            sessionSet.remove(session);
            return sessionSet.isEmpty() ? null : sessionSet;
        });
    }

    /**
     * 发送消息给单个会话
     */
    private void sendToSession(Long pictureId, WebSocketSession session, PictureEditResponseMessage pictureEditResponseMessage) {
        if (session == null || !session.isOpen()) {
            return;
        }
        try {
            TextMessage textMessage = new TextMessage(OBJECT_MAPPER.writeValueAsString(pictureEditResponseMessage));
            sendTextMessage(pictureId, session, textMessage);
        } catch (Exception e) {
            log.warn("发送协同编辑消息失败，pictureId={}, sessionId={}", pictureId, session.getId(), e);
        }
    }

    /**
     * 线程安全地发送单条文本消息，失败时移除该会话
     */
    private void sendTextMessage(Long pictureId, WebSocketSession session, TextMessage textMessage) {
        try {
            synchronized (session) {
                if (session.isOpen()) {
                    session.sendMessage(textMessage);
                }
            }
        } catch (Exception e) {
            log.warn("发送协同编辑消息失败，pictureId={}, sessionId={}", pictureId, session.getId(), e);
            removeSession(pictureId, session);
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
        if (CollUtil.isEmpty(sessionSet)) {
            return;
        }
        // 将消息转换为 JSON 字符串
        String message = OBJECT_MAPPER.writeValueAsString(pictureEditResponseMessage);
        TextMessage textMessage = new TextMessage(message);
        for (WebSocketSession session : Set.copyOf(sessionSet)) {
            if (session.equals(excludeSession)) {
                continue;
            }
            if (!session.isOpen()) {
                removeSession(pictureId, session);
                continue;
            }
            sendTextMessage(pictureId, session, textMessage);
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
