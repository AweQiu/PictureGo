package com.ylh.picturego.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.ylh.picturego.model.dto.spaceuser.SpaceUserAddRequest;
import com.ylh.picturego.model.dto.spaceuser.SpaceUserQueryRequest;
import com.ylh.picturego.model.entity.Space;
import com.ylh.picturego.model.entity.SpaceUser;
import com.baomidou.mybatisplus.extension.service.IService;
import com.ylh.picturego.model.entity.User;
import com.ylh.picturego.model.vo.SpaceUserVO;
import jakarta.servlet.http.HttpServletRequest;

import java.util.List;

/**
* @author V0411
* @description 针对表【space_user】的数据库操作Service
* @createDate 2026-12-01 22:35:16
*/
public interface SpaceUserService extends IService<SpaceUser> {
    /**
     * 创建空间成员
     *
     * @param spaceUserAddRequest 空间成员添加请求
     * @return 创建的成员ID
     */
    long addSpaceUser(SpaceUserAddRequest spaceUserAddRequest);

    /**
     * 校验空间成员
     *
     * @param spaceUser 空间成员
     * @param add 是否为创建时检验
     */
    void validSpaceUser(SpaceUser spaceUser, boolean add);

    /**
     * 获取空间成员包装类（单条）
     *
     * @param spaceUser 空间成员
     * @param request HTTP请求
     * @return 空间成员包装类
     */
    SpaceUserVO getSpaceUserVO(SpaceUser spaceUser, HttpServletRequest request);

    /**
     * 获取空间成员包装类（列表）
     *
     * @param spaceUserList 空间成员列表
     * @param loginUser 登录用户
     * @return 空间成员包装类列表
     */
    List<SpaceUserVO> getSpaceUserVOList(List<SpaceUser> spaceUserList, User loginUser);

    /**
     * 获取查询对象
     *
     * @param spaceUserQueryRequest 空间成员查询请求
     * @return 查询对象
     */
    QueryWrapper<SpaceUser> getQueryWrapper(SpaceUserQueryRequest spaceUserQueryRequest);

    /**
     * 判断用户是否是空间成员
     *
     * @param user 用户
     * @param space 空间
     * @return 是否是空间成员
     */
    boolean isMember(User user, Space space);
}
