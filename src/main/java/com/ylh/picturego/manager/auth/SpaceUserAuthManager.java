package com.ylh.picturego.manager.auth;

import cn.hutool.core.io.resource.ResourceUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONUtil;
import com.ylh.picturego.manager.auth.model.SpaceUserAuthConfig;
import com.ylh.picturego.manager.auth.model.SpaceUserPermissionConstant;
import com.ylh.picturego.manager.auth.model.SpaceUserRole;
import com.ylh.picturego.model.entity.Space;
import com.ylh.picturego.model.entity.SpaceUser;
import com.ylh.picturego.model.entity.User;
import com.ylh.picturego.model.enums.SpaceRoleEnum;
import com.ylh.picturego.model.enums.SpaceTypeEnum;
import com.ylh.picturego.model.vo.SpaceVO;
import com.ylh.picturego.service.SpaceUserService;
import com.ylh.picturego.service.UserService;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 空间用户权限管理
 */
@Component
public class SpaceUserAuthManager {

    @Resource
    private UserService userService;

    @Resource
    private SpaceUserService spaceUserService;

    public static final SpaceUserAuthConfig SPACE_USER_AUTH_CONFIG;

    static {
        // 读取空间用户权限配置文件
        String json = ResourceUtil.readUtf8Str("business/spaceUserAuthConfig.json");
        // 解析结果赋值
        SPACE_USER_AUTH_CONFIG = JSONUtil.toBean(json, SpaceUserAuthConfig.class);
    }

    /**
     * 根据空间用户角色获取权限列表
     *
     * @param spaceUserRole 空间用户角色
     * @return 权限列表
     */
    public List<String> getPermissionsByRole(String spaceUserRole) {
        if (StrUtil.isBlank(spaceUserRole)) {
            return new ArrayList<>();
        }
        SpaceUserRole role = SPACE_USER_AUTH_CONFIG.getRoles()
                .stream()
                .filter(r -> r.getKey().equals(spaceUserRole))
                .findFirst()
                .orElse(null);
        if (role == null) {
            return new ArrayList<>();
        }
        return role.getPermissions();
    }

    /**
     * 获取权限列表
     *
     * @param space 空间
     * @param loginUser 登录用户
     * @return 权限列表
     */
    public List<String> getPermissionList(Space space, User loginUser) {
        if (loginUser == null) {
            return new ArrayList<>();
        }
        // 管理员权限
        List<String> ADMIN_PERMISSIONS = getPermissionsByRole(SpaceRoleEnum.ADMIN.getValue());
        // 公共图库
        if (space == null) {
            if (userService.isAdmin(loginUser)) {
                return ADMIN_PERMISSIONS;
            }
            return Collections.singletonList(SpaceUserPermissionConstant.PICTURE_VIEW);
        }
        SpaceTypeEnum spaceTypeEnum = SpaceTypeEnum.getEnumByValue(space.getSpaceType());
        if (spaceTypeEnum == null) {
            return new ArrayList<>();
        }
        // 根据空间获取对应的权限
        switch (spaceTypeEnum) {
            case PRIVATE:
                // 私有空间，仅本人或管理员有所有权限
                if (space.getUserId().equals(loginUser.getId()) || userService.isAdmin(loginUser)) {
                    return ADMIN_PERMISSIONS;
                } else {
                    return new ArrayList<>();
                }
            case TEAM:
                // 团队空间，查询 SpaceUser 并获取角色和权限
                SpaceUser spaceUser = spaceUserService.lambdaQuery()
                        .eq(SpaceUser::getSpaceId, space.getId())
                        .eq(SpaceUser::getUserId, loginUser.getId())
                        .one();
                if (spaceUser == null) {
                    return new ArrayList<>();
                } else {
                    return getPermissionsByRole(spaceUser.getSpaceRole());
                }
        }
        return new ArrayList<>();
    }

    /**
     * 根据空间权限隐藏空间用量信息
     * <p>
     * 只有系统管理员或拥有空间管理权限的用户可以查看空间用量（已用容量、已用数量），
     * 其他用户看到的用量统一置为 0。
     *
     * @param space     空间
     * @param spaceVO   空间封装类
     * @param loginUser 登录用户
     */
    public void hideSpaceUsageIfNoPermission(Space space, SpaceVO spaceVO, User loginUser) {
        if (spaceVO == null) {
            return;
        }
        if (space != null && loginUser != null) {
            // 系统管理员或拥有空间管理权限的用户可以查看用量
            if (userService.isAdmin(loginUser)) {
                return;
            }
            List<String> permissionList = getPermissionList(space, loginUser);
            if (permissionList.contains(SpaceUserPermissionConstant.SPACE_USER_MANAGE)) {
                return;
            }
        }
        // 隐藏空间用量信息
        spaceVO.setTotalSize(0L);
        spaceVO.setTotalCount(0L);
    }
}
