package com.ylh.picturego.manager.websocket.disruptor;

import cn.hutool.json.JSONUtil;
import com.lmax.disruptor.WorkHandler;
import com.ylh.picturego.manager.websocket.PictureEditHandler;
import com.ylh.picturego.manager.websocket.model.PictureEditMessageTypeEnum;
import com.ylh.picturego.manager.websocket.model.PictureEditRequestMessage;
import com.ylh.picturego.manager.websocket.model.PictureEditResponseMessage;
import com.ylh.picturego.model.entity.User;
import com.ylh.picturego.model.vo.UserVO;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.TextMessage;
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
    public void onEvent(PictureEditEvent pictureEditEvent) throws Exception {
        PictureEditRequestMessage pictureEditRequestMessage = pictureEditEvent.getPictureEditRequestMessage();
        WebSocketSession session = pictureEditEvent.getSession();
        User user = pictureEditEvent.getUser();
        Long pictureId = pictureEditEvent.getPictureId();
        // 获取消息类型
        String type = pictureEditRequestMessage.getType();
        PictureEditMessageTypeEnum messageType = PictureEditMessageTypeEnum.getEnumByValue(type);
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
                PictureEditResponseMessage pictureEditResponseMessage = PictureEditResponseMessage.builder()
                        .type(PictureEditMessageTypeEnum.ERROR.getValue())
                        .message("无效的消息类型")
                        .user(UserVO.objToVo(user))
                        .build();
                session.sendMessage(new TextMessage(JSONUtil.toJsonStr(pictureEditResponseMessage)));
                break;
        }
    }
}