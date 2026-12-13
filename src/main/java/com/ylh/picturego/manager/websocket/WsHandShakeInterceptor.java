package com.ylh.picturego.manager.websocket;

import cn.hutool.core.util.ObjUtil;
import cn.hutool.core.util.StrUtil;
import com.ylh.picturego.constant.SpaceConstant;
import com.ylh.picturego.manager.auth.SpaceUserAuthManager;
import com.ylh.picturego.manager.auth.model.SpaceUserPermissionConstant;
import com.ylh.picturego.model.entity.Picture;
import com.ylh.picturego.model.entity.Space;
import com.ylh.picturego.model.entity.User;
import com.ylh.picturego.model.enums.SpaceTypeEnum;
import com.ylh.picturego.service.PictureService;
import com.ylh.picturego.service.SpaceService;
import com.ylh.picturego.service.SpaceUserService;
import com.ylh.picturego.service.UserService;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.server.HandshakeInterceptor;

import java.util.List;
import java.util.Map;

/**
 * WebSocket 拦截器，建立连接前要先校验
 */
@Component
@Slf4j
public class WsHandShakeInterceptor implements HandshakeInterceptor {

    @Resource
    private UserService userService;

    @Resource
    private PictureService pictureService;

    @Resource
    private SpaceService spaceService;

    @Resource
    private SpaceUserAuthManager spaceUserAuthManager;

    /**
     * 建立连接前要先校验
     *
     * @param request    请求
     * @param response   响应
     * @param wsHandler  处理器
     * @param attributes 给 WebSocketSession 会话设置属性
     * @return 是否允许建立连接
     * @throws Exception 异常
     */
    @Override
    public boolean beforeHandshake(ServerHttpRequest request, ServerHttpResponse response, WebSocketHandler wsHandler, Map<String, Object> attributes) throws Exception {
        if (request instanceof ServletServerHttpRequest) {
            HttpServletRequest httpServletRequest = ((ServletServerHttpRequest) request).getServletRequest();
            // 获取登录用户
            User loginUser = userService.getLoginUser(httpServletRequest);
            if (ObjUtil.isEmpty(loginUser)) {
                log.error("WebSocket 连接建立失败，用户未登录");
                return false;
            }
            // 从请求获取参数
            String pictureIdStr = httpServletRequest.getParameter("pictureId");
            if (StrUtil.isBlank(pictureIdStr)) {
                log.error("WebSocket 连接建立失败，缺少图片 ID 参数");
                return false;
            }
            // 解析图片 ID，统一以 Long 类型存储，避免会话属性取值时类型不一致
            long pictureId;
            try {
                pictureId = Long.parseLong(pictureIdStr);
            } catch (NumberFormatException e) {
                log.error("WebSocket 连接建立失败，图片 ID 格式非法：{}", pictureIdStr);
                return false;
            }
            // 校验图片
            Picture picture = pictureService.getById(pictureId);
            if (ObjUtil.isEmpty(picture)) {
                log.error("WebSocket 连接建立失败，图片不存在");
                return false;
            }
            // 校验图片空间
            Space space = null;
            Long spaceId = picture.getSpaceId();
            if (spaceId != null && !spaceId.equals(SpaceConstant.PUBLIC_SPACE_ID)) {
                space = spaceService.getById(spaceId);
                if (ObjUtil.isEmpty(space)) {
                    log.error("WebSocket 连接建立失败，图片空间不存在");
                    return false;
                }
                if (!space.getSpaceType().equals(SpaceTypeEnum.TEAM.getValue())) {
                    log.error("WebSocket 连接建立失败，图片空间不是团队空间");
                    return false;
                }
            }
            // 校验用户在空间中的权限
            List<String> permissionList = spaceUserAuthManager.getPermissionList(space, loginUser);
            if (!permissionList.contains(SpaceUserPermissionConstant.PICTURE_EDIT)) {
                log.error("WebSocket 连接建立失败，用户没有图片编辑权限");
                return false;
            }
            // 设置用户登录信息到 WebSocket 会话中
            attributes.put("user", loginUser);
            attributes.put("userId", loginUser.getId());
            attributes.put("pictureId", pictureId);
        }
        return true;
    }

    /**
     * 建立连接后
     *
     * @param request   请求
     * @param response  响应
     * @param wsHandler 处理器
     * @param exception 异常
     */
    @Override
    public void afterHandshake(ServerHttpRequest request, ServerHttpResponse response, WebSocketHandler wsHandler, @Nullable Exception exception) {

    }
}
