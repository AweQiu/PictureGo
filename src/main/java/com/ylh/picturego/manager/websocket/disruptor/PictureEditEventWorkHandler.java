package com.ylh.picturego.manager.websocket.disruptor;

import com.lmax.disruptor.WorkHandler;
import com.ylh.picturego.manager.websocket.PictureEditHandler;
import com.ylh.picturego.manager.websocket.model.PictureEditMessageTypeEnum;
import com.ylh.picturego.manager.websocket.model.PictureEditRequestMessage;
import com.ylh.picturego.model.entity.User;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketSession;

/**
 * 图片编辑事件处理器（消费者）
 */
@Component
@Slf4j
public class PictureEditEventWorkHandler implements WorkHandler<PictureEditEvent> {

    @Resource
    private PictureEditHandler pictureEditHandler;

    /**
     * 处理图片编辑事件
     *
     * @param pictureEditEvent 图片编辑事件
     */
    @Override
    public void onEvent(PictureEditEvent pictureEditEvent) {
        WebSocketSession session = pictureEditEvent.getSession();
        User user = pictureEditEvent.getUser();
        Long pictureId = pictureEditEvent.getPictureId();
        if (session == null || user == null || pictureId == null) {
            return;
        }
        try {
            // 连接建立事件：同步编辑历史、登记会话并广播加入（由队列顺序处理，避免与编辑动作乱序）
            if (pictureEditEvent.isConnectionOpened()) {
                pictureEditHandler.handleConnectionOpenedMessage(session, user, pictureId);
                return;
            }
            // 连接关闭事件：只释放该会话持有的编辑锁，不要求会话仍处于打开状态
            if (pictureEditEvent.isConnectionClosed()) {
                pictureEditHandler.handleConnectionClosedMessage(session, user, pictureId);
                return;
            }
            // 迟到的消息事件（会话已关闭）直接丢弃，避免关闭后又被重新写入编辑锁
            if (!session.isOpen()) {
                return;
            }
            PictureEditRequestMessage pictureEditRequestMessage = pictureEditEvent.getPictureEditRequestMessage();
            if (pictureEditRequestMessage == null) {
                return;
            }
            // 获取消息类型
            PictureEditMessageTypeEnum messageType = PictureEditMessageTypeEnum.getEnumByValue(pictureEditRequestMessage.getType());
            if (messageType == null) {
                pictureEditHandler.sendErrorMessage(session, user, "无效的消息类型");
                return;
            }
            // 根据消息类型进行处理
            switch (messageType) {
                case ENTER_EDIT:
                    pictureEditHandler.handleEnterEditMessage(pictureEditRequestMessage, session, user, pictureId);
                    break;
                case EDIT_ACTION:
                    pictureEditHandler.handleEditActionMessage(pictureEditRequestMessage, session, user, pictureId);
                    break;
                case EXIT_EDIT:
                    pictureEditHandler.handleExitEditMessage(pictureEditRequestMessage, session, user, pictureId);
                    break;
                default:
                    // 其他消息类型，返回错误提示
                    pictureEditHandler.sendErrorMessage(session, user, "无效的消息类型");
                    break;
            }
        } catch (Exception e) {
            // 单条事件异常不能终止 Disruptor 消费线程
            log.error("处理图片协同编辑事件失败，pictureId={}", pictureId, e);
        }
    }
}
