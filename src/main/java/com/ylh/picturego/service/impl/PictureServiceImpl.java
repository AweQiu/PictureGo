package com.ylh.picturego.service.impl;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.lang.TypeReference;
import cn.hutool.core.util.BooleanUtil;
import cn.hutool.core.util.ObjUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.ylh.picturego.api.aliyunai.AliYunAiApi;
import com.ylh.picturego.api.aliyunai.model.CreateOutPaintingTaskRequest;
import com.ylh.picturego.api.aliyunai.model.CreateOutPaintingTaskResponse;
import com.ylh.picturego.api.imagesearch.ImageSearchApiFacade;
import com.ylh.picturego.api.imagesearch.model.ImageSearchResult;
import com.ylh.picturego.constant.SpaceConstant;
import com.ylh.picturego.exception.BusinessException;
import com.ylh.picturego.exception.ErrorCode;
import com.ylh.picturego.exception.ThrowUtils;
import com.ylh.picturego.manager.CosManager;
import com.ylh.picturego.manager.PictureFileCleaner;
import com.ylh.picturego.manager.auth.SpaceUserAuthManager;
import com.ylh.picturego.manager.auth.StpKit;
import com.ylh.picturego.manager.auth.model.SpaceUserPermissionConstant;
import com.ylh.picturego.manager.cache.MultiLevelCache;
import com.ylh.picturego.manager.upload.FilePictureUpload;
import com.ylh.picturego.manager.upload.PictureUploadTemplate;
import com.ylh.picturego.manager.upload.UrlPictureUpload;
import com.ylh.picturego.manager.websocket.PictureEditHistoryService;
import com.ylh.picturego.model.dto.file.UploadPictureResult;
import com.ylh.picturego.model.dto.picture.*;
import com.ylh.picturego.model.entity.Picture;
import com.ylh.picturego.model.entity.Space;
import com.ylh.picturego.model.entity.User;
import com.ylh.picturego.model.enums.PictureReviewStatusEnum;
import com.ylh.picturego.model.enums.SpaceTypeEnum;
import com.ylh.picturego.model.vo.BatchImagePreviewVO;
import com.ylh.picturego.model.vo.PictureTagCategory;
import com.ylh.picturego.model.vo.PictureVO;
import com.ylh.picturego.model.vo.UserVO;
import com.ylh.picturego.service.PictureService;
import com.ylh.picturego.mapper.PictureMapper;
import com.ylh.picturego.service.SpaceService;
import com.ylh.picturego.service.UserService;
import com.ylh.picturego.utils.ColorUtil;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.awt.*;
import java.io.IOException;
import java.util.*;
import java.util.List;
import java.util.stream.Collectors;

/**
* @author V0411
* @description 针对表【picture(图片表)】的数据库操作Service实现
* @createDate 2026-10-16 16:24:36
*/
@Slf4j
@Service
public class PictureServiceImpl extends ServiceImpl<PictureMapper, Picture> implements PictureService {

    /**
     * 图片列表缓存 key 前缀（沿用原 Controller 中的取值，保证历史缓存 key 不变）
     */
    private static final String LIST_PICTURE_VO_CACHE_PREFIX = "picturego:listPictureVOByPage";

    /**
     * AI 扩图默认提示词（万相通用图像编辑模型要求必填）
     */
    private static final String DEFAULT_OUT_PAINTING_PROMPT = "扩展画面，保持原有风格、光影和内容自然衔接";

    /**
     * 批量抓取图片最大翻页次数
     */
    private static final int BATCH_MAX_PAGES = 10;

    /**
     * 批量抓取 起始下标 + 数量 的上限
     */
    private static final int BATCH_MAX_RANGE = 200;

    @Resource
    private UserService userService;

    @Resource
    private SpaceService spaceService;

    @Resource
    private FilePictureUpload filePictureUpload;

    @Resource
    private UrlPictureUpload urlPictureUpload;

    @Resource
    private CosManager cosManager;

    @Resource
    private PictureFileCleaner pictureFileCleaner;

    @Resource
    private SpaceUserAuthManager spaceUserAuthManager;

    @Resource
    private TransactionTemplate transactionTemplate;

    @Resource
    private MultiLevelCache multiLevelCache;

    @Resource
    private AliYunAiApi aliYunAiApi;

    @Resource
    private PictureEditHistoryService pictureEditHistoryService;

    @Override
    public void validPicture(Picture picture) {
        ThrowUtils.throwIf(picture == null, ErrorCode.PARAMS_ERROR, "图片信息为空");
        // 从对象取值
        Long id = picture.getId();
        String url = picture.getUrl();
        String introduction = picture.getIntroduction();
        // 修改信息时，id不能为空
        ThrowUtils.throwIf(ObjUtil.isNull(id), ErrorCode.PARAMS_ERROR);
        if (StrUtil.isNotBlank(url)) {
            ThrowUtils.throwIf(url.length() > 1024, ErrorCode.PARAMS_ERROR, "图片地址长度超过1024");
        }
        if (StrUtil.isNotBlank(introduction)) {
            ThrowUtils.throwIf(introduction.length() > 800, ErrorCode.PARAMS_ERROR, "图片介绍长度超过800");
        }
    }

    @Override
    public PictureVO uploadPicture(Object inputSource, PictureUploadRequest pictureUploadRequest, User loginUser) {
        // 校验参数
        ThrowUtils.throwIf(loginUser == null, ErrorCode.NOT_LOGIN_ERROR, "未登录");
        ThrowUtils.throwIf(pictureUploadRequest == null, ErrorCode.PARAMS_ERROR, "上传图片参数为空");
        // 校验空间
        Long spaceId = pictureUploadRequest.getSpaceId();
        if (!ObjUtil.equal(spaceId, SpaceConstant.PUBLIC_SPACE_ID)) {
            // 校验空间是否存在
            Space space = spaceService.getById(spaceId);
            ThrowUtils.throwIf(space == null, ErrorCode.NOT_FOUND_ERROR, "空间不存在");
            // 校验空间权限
            spaceService.checkSpaceAuth(loginUser, space);
            // 校验空间额度
            ThrowUtils.throwIf(space.getTotalCount() >= space.getMaxCount(), ErrorCode.NO_AUTH_ERROR, "空间图片数量超出限制");
            ThrowUtils.throwIf(space.getTotalSize() >= space.getMaxSize(), ErrorCode.NO_AUTH_ERROR, "空间图片大小超出限制");
        }
        Long picId = pictureUploadRequest.getId();
        boolean isUpdate = picId != null && picId > 0;
        // 如果是修改，则校验图片是否存在
        Picture oldPicture;
        if (isUpdate) {
            oldPicture = this.getById(picId);
            ThrowUtils.throwIf(oldPicture == null, ErrorCode.NOT_FOUND_ERROR, "图片不存在");
            // 权限校验
            this.checkPictureAuth(oldPicture, loginUser); // 已经使用注解鉴权
            // 校验图片空间是否一致
            // 没有传递spaceId，则复用原有spaceId（兼容公共图库，公共图库图片spaceId == 0L）
            if (ObjUtil.equal(spaceId, SpaceConstant.PUBLIC_SPACE_ID)) {
                spaceId = oldPicture.getSpaceId();
            } else {
                ThrowUtils.throwIf(!oldPicture.getSpaceId().equals(spaceId), ErrorCode.NO_AUTH_ERROR, "图片空间不一致");
            }
        } else {
            oldPicture = null;
        }
        // 上传图片，按照用户id划分目录
        String uploadPathPrefix = null;
        if (ObjUtil.equal(spaceId, SpaceConstant.PUBLIC_SPACE_ID)) {
            // 公共图库
            uploadPathPrefix = String.format("/public/%s", loginUser.getId());
        }else {
            // 空间图库
            uploadPathPrefix = String.format("/space/%s", spaceId);
        }
        // 根据inputSource的类型，区分上传方式，默认使用文件上传方式
        PictureUploadTemplate pictureUploadTemplate = filePictureUpload;
        // 如果inputSource是String类型，则使用url上传方式
        if (inputSource instanceof String) {
            pictureUploadTemplate = urlPictureUpload;
        }
        UploadPictureResult uploadPictureResult = pictureUploadTemplate.uploadPicture(inputSource, uploadPathPrefix);
        // 构造图片信息
        Picture newPicture = Picture.builder()
                .url(uploadPictureResult.getUrl())
                .thumbnailUrl(uploadPictureResult.getThumbnailUrl())
                .name(uploadPictureResult.getName())
                .picSize(uploadPictureResult.getPicSize())
                .picWidth(uploadPictureResult.getPicWidth())
                .picHeight(uploadPictureResult.getPicHeight())
                .picScale(uploadPictureResult.getPicScale())
                .picFormat(uploadPictureResult.getPicFormat())
                .picColor(uploadPictureResult.getPicColor())
                .userId(loginUser.getId())
                .spaceId(spaceId) // 指定空间id
                .build();
        // 逐字段填充扩展参数,外层传了才覆盖，未传则保留上传解析值
        if (StrUtil.isNotBlank(pictureUploadRequest.getName())) {
            newPicture.setName(pictureUploadRequest.getName());
        }
        if (pictureUploadRequest.getIntroduction() != null) {
            newPicture.setIntroduction(pictureUploadRequest.getIntroduction());
        }
        if (pictureUploadRequest.getCategory() != null) {
            newPicture.setCategory(pictureUploadRequest.getCategory());
        }
        if (CollUtil.isNotEmpty(pictureUploadRequest.getTags())) {
            newPicture.setTags(JSONUtil.toJsonStr(pictureUploadRequest.getTags()));
        }
        // 补充审核参数
        this.fillReviewParams(newPicture, loginUser);
        // 操作数据库
        if (picId != null) {
            // 修改则补充id和更新时间
            newPicture.setId(picId);
            newPicture.setEditTime(new Date());
        }
        // 开启事务
        Long finalSpaceId = spaceId;
        transactionTemplate.execute(status -> {
            // 插入数据
            boolean result = this.saveOrUpdate(newPicture);
            ThrowUtils.throwIf(!result, ErrorCode.SYSTEM_ERROR, "上传数据库失败");
            // 私有空间操作
            if (!ObjUtil.equal(finalSpaceId, SpaceConstant.PUBLIC_SPACE_ID)) {
                // 校验空间
                Space space = spaceService.getById(finalSpaceId);
                ThrowUtils.throwIf(space == null, ErrorCode.NOT_FOUND_ERROR, "空间不存在");
                // 计算空间额度变化
                long deltaSize = isUpdate
                        ? newPicture.getPicSize() - oldPicture.getPicSize()
                        : newPicture.getPicSize();
                // 更新空间使用额度
                boolean updateSpaceUsage = spaceService.lambdaUpdate()
                        .eq(Space::getId, finalSpaceId)
                        .setSql("totalSize = totalSize + " + deltaSize)
                        .setSql("totalCount = totalCount + " + (isUpdate ? 0 : 1))
                        .update();
                ThrowUtils.throwIf(!updateSpaceUsage, ErrorCode.SYSTEM_ERROR, "空间额度更新失败");
            }
            return newPicture;
        });
        // 删除旧图片
        if (oldPicture != null) {
            this.clearPictureFile(oldPicture);
        }
        // 图片内容已变更（重传/AI扩图/保存编辑）：清空未保存的协同编辑历史，后续进入者从新图开始
        if (isUpdate) {
            pictureEditHistoryService.clear(picId);
        }
        return PictureVO.objToVo(newPicture);
    }

    @Override
    public void deletePicture(Long pictureId, User loginUser) {
        ThrowUtils.throwIf(pictureId == null || pictureId <= 0, ErrorCode.PARAMS_ERROR, "图片id异常");
        ThrowUtils.throwIf(loginUser == null, ErrorCode.NOT_LOGIN_ERROR, "未登录");
        // 存在性校验
        Picture oldPicture = this.getById(pictureId);
        ThrowUtils.throwIf(oldPicture == null, ErrorCode.NOT_FOUND_ERROR, "图片不存在");
//        // 空间权限校验
//        this.checkPictureAuth(oldPicture, loginUser); // 已经使用注解鉴权
        // 开启事务
        transactionTemplate.execute(status -> {
            // 操作数据库
            boolean result = this.removeById(pictureId);
            ThrowUtils.throwIf(!result, ErrorCode.OPERATION_ERROR, "图片删除失败");
            // 私有空间操作
            Long spaceId = oldPicture.getSpaceId();
            if (!ObjUtil.equal(spaceId, SpaceConstant.PUBLIC_SPACE_ID)) {
                // 校验空间
                Space space = spaceService.getById(spaceId);
                ThrowUtils.throwIf(space == null, ErrorCode.NOT_FOUND_ERROR, "空间不存在");
                // 释放额度
                boolean updateSpaceUsage = spaceService.lambdaUpdate()
                        .eq(Space::getId, spaceId)
                        .setSql("totalSize = totalSize - " + oldPicture.getPicSize())
                        .setSql("totalCount = totalCount - 1")
                        .update();
                ThrowUtils.throwIf(!updateSpaceUsage, ErrorCode.SYSTEM_ERROR, "空间额度释放失败");
            }
            return true;
        });
        // 清理图片文件
        this.clearPictureFile(oldPicture);
        // 图片已删除：同步清理协同编辑历史
        pictureEditHistoryService.clear(pictureId);
    }

    @Override
    public void editPicture(PictureEditRequest pictureEditRequest, User loginUser) {
        ThrowUtils.throwIf(pictureEditRequest == null, ErrorCode.PARAMS_ERROR);
        // 用户编辑与管理端更新业务逻辑一致，统一复用 updatePicture
        PictureUpdateRequest pictureUpdateRequest = new PictureUpdateRequest();
        BeanUtil.copyProperties(pictureEditRequest, pictureUpdateRequest);
        this.updatePicture(pictureUpdateRequest, loginUser);
    }

    @Override
    public void updatePicture(PictureUpdateRequest pictureUpdateRequest, User loginUser) {
        ThrowUtils.throwIf(pictureUpdateRequest == null, ErrorCode.PARAMS_ERROR);
        // DTO类转实体类
        Picture picture = new Picture();
        BeanUtil.copyProperties(pictureUpdateRequest, picture);
        // List列表转String（null 表示不修改标签，避免 JSONUtil.toJsonStr(null) 写入字符串 "null"）
        if (pictureUpdateRequest.getTags() != null) {
            picture.setTags(JSONUtil.toJsonStr(pictureUpdateRequest.getTags()));
        }
        // 校验图片
        this.validPicture(picture);
        // 存在性校验
        long id = pictureUpdateRequest.getId();
        Picture oldPicture = this.getById(id);
        ThrowUtils.throwIf(oldPicture == null, ErrorCode.NOT_FOUND_ERROR, "图片不存在");
        // 补齐空间信息，避免审核参数按缺省值把私有空间图片误判为公共图库
        picture.setSpaceId(oldPicture.getSpaceId());
        // 补充审核参数
        this.fillReviewParams(picture, loginUser);
        // 操作数据库
        ThrowUtils.throwIf(!this.updateById(picture), ErrorCode.OPERATION_ERROR, "图片更新失败");
    }

    @Override
    public PictureVO getPictureVO(Picture picture) {
        // 对象转封装类
        PictureVO pictureVO = PictureVO.objToVo(picture);
        // 关联查询用户信息
        Long userId = picture.getUserId();
        if (userId != null && userId > 0) {
            User user = userService.getById(userId);
            pictureVO.setUserVO(UserVO.objToVo(user));
        }
        return pictureVO;
    }

    @Override
    public Page<PictureVO> getPictureVOPage(Page<Picture> picturePage) {
        List<Picture> pictureList = picturePage.getRecords();
        Page<PictureVO> pictureVOPage = new Page<>(picturePage.getCurrent(), picturePage.getSize(), picturePage.getTotal());
        if (CollUtil.isEmpty(pictureList)) {
            return pictureVOPage;
        }
        // 对象列表转封装对象列表，此时PictureVO对象中不包含UserVO对象
        List<PictureVO> pictureVOList = pictureList.stream().map(PictureVO::objToVo).collect(Collectors.toList());
        // 关联查询用户信息
        Set<Long> userIdSet = pictureList.stream().map(Picture::getUserId).collect(Collectors.toSet());
        Map<Long, List<User>> userIdUserListMap = userService.listByIds(userIdSet).stream()
                .collect(Collectors.groupingBy(User::getId));
        // 填充用户信息
        pictureVOList.forEach(pictureVO -> {
            Long userId = pictureVO.getUserId();
            User user = null;
            if (userIdUserListMap.containsKey(userId)) {
                user = userIdUserListMap.get(userId).getFirst();
            }
            UserVO userVO = UserVO.objToVo(user);
            if (userVO == null) {
                userVO = UserVO.builder().userName("用户已注销").build();
            }
            pictureVO.setUserVO(userVO);
        });
        pictureVOPage.setRecords(pictureVOList);
        return pictureVOPage;
    }

    @Override
    public Picture getPictureById(Long id) {
        ThrowUtils.throwIf(id <= 0, ErrorCode.PARAMS_ERROR, "图片ID有误");
        // 查询数据库
        Picture picture = this.getById(id);
        ThrowUtils.throwIf(picture == null, ErrorCode.NOT_FOUND_ERROR, "图片不存在");
        return picture;
    }

    @Override
    public PictureVO getPictureVOById(Long id, User loginUser) {
        ThrowUtils.throwIf(id <= 0, ErrorCode.PARAMS_ERROR, "图片ID有误");
        // 查询数据库
        Picture picture = this.getById(id);
        ThrowUtils.throwIf(picture == null, ErrorCode.NOT_FOUND_ERROR, "图片不存在");
        // 空间权限校验
        Long spaceId = picture.getSpaceId();
        Space space = null;
        if (!ObjUtil.equal(spaceId, SpaceConstant.PUBLIC_SPACE_ID)) {
            // 必须有查阅权限
            boolean hasPermission = StpKit.SPACE.hasPermission(SpaceUserPermissionConstant.PICTURE_VIEW);
            ThrowUtils.throwIf(!hasPermission, ErrorCode.NO_AUTH_ERROR, "无空间权限");
            space = spaceService.getById(spaceId);
            ThrowUtils.throwIf(space == null, ErrorCode.NOT_FOUND_ERROR, "空间不存在");
        }else {
            // 公共图库只对外返回审核通过的图片
            // 管理员（需要进入详情页审核）和图片作者本人可查看未过审图片
            boolean isReviewPass = ObjUtil.equal(picture.getReviewStatus(), PictureReviewStatusEnum.PASS.getValue());
            boolean isAdmin = userService.isAdmin(loginUser);
            boolean isOwner = loginUser != null && ObjUtil.equal(picture.getUserId(), loginUser.getId());
            ThrowUtils.throwIf(
                    !isReviewPass && !isAdmin && !isOwner,
                    ErrorCode.OPERATION_ERROR, "图片审核未通过");
        }
        // 获取权限列表
        List<String> permissionList = spaceUserAuthManager.getPermissionList(space, loginUser);
        PictureVO pictureVO = this.getPictureVO(picture);
        pictureVO.setPermissionList(permissionList);
        // 获取图片VO
        return pictureVO;
    }

    @Override
    public Page<Picture> listPictureByPage(PictureQueryRequest pictureQueryRequest) {
        // 管理员只能管理公共图库
        pictureQueryRequest.setIsPublic(true);
        // 查询数据库
        return this.page(
                new Page<>(pictureQueryRequest.getCurrent(), pictureQueryRequest.getPageSize()),
                this.getQueryWrapper(pictureQueryRequest)
        );
    }

    @Override
    public Page<PictureVO> listPictureVOPage(PictureQueryRequest pictureQueryRequest, User loginUser) {
        this.prepareListQuery(pictureQueryRequest, loginUser);
        return this.queryPictureVOPage(pictureQueryRequest);
    }

    @Override
    public Page<PictureVO> listPictureVOPageWithCache(PictureQueryRequest pictureQueryRequest, User loginUser) {
        // 先做分页校验、空间权限校验和查询条件规范化，保证缓存 key 正确且私有空间不越权
        this.prepareListQuery(pictureQueryRequest, loginUser);
        // 读多级缓存，未命中则回源查询并回填缓存
        return multiLevelCache.getOrLoad(
                LIST_PICTURE_VO_CACHE_PREFIX,
                pictureQueryRequest,
                new TypeReference<Page<PictureVO>>() {},
                () -> this.queryPictureVOPage(pictureQueryRequest));
    }

    @Override
    public PictureTagCategory getPictureTagCategory() {
        PictureTagCategory pictureTagCategory = new PictureTagCategory();
        // 静态标签列表
        List<String> tagList = Arrays.asList("热门", "搞笑", "生活", "高清", "艺术", "动漫", "商务", "其他");
        // 静态分类列表
        List<String> categoryList = Arrays.asList("模板", "电商", "表情包", "素材", "海报", "二次元", "其他");
        // 赋值
        pictureTagCategory.setTags(tagList);
        pictureTagCategory.setCategories(categoryList);
        return pictureTagCategory;
    }

    /**
     * 图片列表查询的公共前置处理：分页校验 + 空间权限校验 + 查询条件规范化
     *
     * @param pictureQueryRequest 图片查询请求
     * @param loginUser 登录用户（允许为 null，公共图库支持匿名访问）
     */
    private void prepareListQuery(PictureQueryRequest pictureQueryRequest, User loginUser) {
        // 限制爬虫
        ThrowUtils.throwIf(pictureQueryRequest.getPageSize() > 20, ErrorCode.PARAMS_ERROR, "分页大小不能超过20");
        // 空间权限校验
        Long spaceId = pictureQueryRequest.getSpaceId();
        if (ObjUtil.equal(spaceId, SpaceConstant.PUBLIC_SPACE_ID)) {
            // 公共图库
            // 只允许查询通过审核的图片
            pictureQueryRequest.setReviewStatus(PictureReviewStatusEnum.PASS.getValue());
            pictureQueryRequest.setIsPublic(true);
        } else {
            // 私有空间
            // 必须有查阅权限
            boolean hasPermission = StpKit.SPACE.hasPermission(SpaceUserPermissionConstant.PICTURE_VIEW);
            ThrowUtils.throwIf(!hasPermission, ErrorCode.NO_AUTH_ERROR, "无空间权限");
            pictureQueryRequest.setIsPublic(false);
        }
    }

    /**
     * 查询图片分页并转换为 PictureVO 分页
     *
     * @param pictureQueryRequest 图片查询请求
     * @return 图片封装类分页
     */
    private Page<PictureVO> queryPictureVOPage(PictureQueryRequest pictureQueryRequest) {
        // 查询数据库
        Page<Picture> picturePage = this.page(
                new Page<>(pictureQueryRequest.getCurrent(), pictureQueryRequest.getPageSize()),
                this.getQueryWrapper(pictureQueryRequest)
        );
        // 获取封装类
        return this.getPictureVOPage(picturePage);
    }

    @Override
    public QueryWrapper<Picture> getQueryWrapper(PictureQueryRequest pictureQueryRequest) {
        QueryWrapper<Picture> queryWrapper = new QueryWrapper<>();
        if (pictureQueryRequest == null) {
            return queryWrapper;
        }
        // 从对象中取值
        Long id = pictureQueryRequest.getId();
        String name = pictureQueryRequest.getName();
        String introduction = pictureQueryRequest.getIntroduction();
        String category = pictureQueryRequest.getCategory();
        List<String> tags = pictureQueryRequest.getTags();
        Integer reviewStatus = pictureQueryRequest.getReviewStatus();
        String reviewMessage = pictureQueryRequest.getReviewMessage();
        Long reviewerId = pictureQueryRequest.getReviewerId();
//        Date reviewTime = pictureQueryRequest.getReviewTime();
        Long picSize = pictureQueryRequest.getPicSize();
        Integer picWidth = pictureQueryRequest.getPicWidth();
        Integer picHeight = pictureQueryRequest.getPicHeight();
        Double picScale = pictureQueryRequest.getPicScale();
        String picFormat = pictureQueryRequest.getPicFormat();
        String searchText = pictureQueryRequest.getSearchText();
        Long userId = pictureQueryRequest.getUserId();
        Long spaceId = pictureQueryRequest.getSpaceId();
        boolean isPublic = BooleanUtil.isTrue(pictureQueryRequest.getIsPublic());
        // 查询时间范围
        Date startEditTime = pictureQueryRequest.getStartEditTime();
        Date endEditTime = pictureQueryRequest.getEndEditTime();
        // 排序字段和排序方式
        String sortField = pictureQueryRequest.getSortField();
        String sortOrder = pictureQueryRequest.getSortOrder();
        // 从多字段搜索
        if (StrUtil.isNotBlank(searchText)) {
            queryWrapper.and(
                    qw -> qw.like("name", searchText)
                    .or()
                    .like("introduction", searchText));
        }
        queryWrapper.eq(ObjUtil.isNotNull(id), "id", id)
                .eq(ObjUtil.isNotNull(userId), "userId", userId)
                .eq(!ObjUtil.equal(spaceId, SpaceConstant.PUBLIC_SPACE_ID), "spaceId", spaceId)
                .eq(isPublic, "spaceId", SpaceConstant.PUBLIC_SPACE_ID)
                .like(StrUtil.isNotBlank(name), "name", name)
                .like(StrUtil.isNotBlank(introduction), "introduction", introduction)
                .eq(StrUtil.isNotBlank(category), "category", category)
                .eq(ObjUtil.isNotNull(reviewStatus), "reviewStatus", reviewStatus)
                .like(StrUtil.isNotBlank(reviewMessage), "reviewMessage", reviewMessage)
                .eq(ObjUtil.isNotNull(reviewerId), "reviewerId", reviewerId)
//                .eq(ObjUtil.isNotNull(reviewTime), "reviewTime", reviewTime)
                .ge(ObjUtil.isNotNull(startEditTime), "editTime", startEditTime) // 开始编辑时间大于等于
                .le(ObjUtil.isNotNull(endEditTime), "editTime", endEditTime) // 结束编辑时间小于等于
                .eq(ObjUtil.isNotNull(picSize), "picSize", picSize)
                .eq(ObjUtil.isNotNull(picWidth), "picWidth", picWidth)
                .eq(ObjUtil.isNotNull(picHeight), "picHeight", picHeight)
                .eq(ObjUtil.isNotNull(picScale), "picScale", picScale)
                .like(StrUtil.isNotBlank(picFormat), "picFormat", picFormat);
        // JSON数组查询
        if (CollUtil.isNotEmpty(tags)) {
            for (String tag : tags) {
                queryWrapper.like("tags", "\"" + tag + "\"");
            }
        }
        // 排序
        queryWrapper.orderBy(StrUtil.isNotEmpty(sortField), sortOrder.equals("asc"), sortField);
        return queryWrapper;
    }

    @Override
    public void reviewPicture(PictureReviewRequest pictureReviewRequest, User loginUser) {
        // 校验参数
        ThrowUtils.throwIf(pictureReviewRequest == null, ErrorCode.PARAMS_ERROR, "审核图片参数为空");
        Long id = pictureReviewRequest.getId();
        PictureReviewStatusEnum reviewStatus = PictureReviewStatusEnum.getEnumByValue(pictureReviewRequest.getReviewStatus());
        String reviewMessage = pictureReviewRequest.getReviewMessage();
        ThrowUtils.throwIf(
                id == null ||
                reviewStatus == null ||
                reviewStatus.equals(PictureReviewStatusEnum.REVIEWING), // 不允许审核状态设置为审核中
                ErrorCode.PARAMS_ERROR);
        // 判断图片是否存在
        Picture oldPicture = this.getById(id);
        ThrowUtils.throwIf(oldPicture == null, ErrorCode.NOT_FOUND_ERROR, "图片不存在");
        // 校验审核状态是否重复
        ThrowUtils.throwIf(
                oldPicture.getReviewStatus().equals(reviewStatus.getValue()),
                ErrorCode.PARAMS_ERROR, "审核状态未改变");
        // 审核通过且未填写意见时，默认填充“审核通过”
        if (reviewStatus == PictureReviewStatusEnum.PASS && StrUtil.isBlank(reviewMessage)) {
            reviewMessage = "审核通过";
        }
        // 数据库操作
        Picture newPicture = Picture.builder()
                .id(id)
                .reviewStatus(reviewStatus.getValue())
                .reviewMessage(reviewMessage)
                .reviewTime(new Date())
                .reviewerId(loginUser.getId())
                .build();
        ThrowUtils.throwIf(!this.updateById(newPicture), ErrorCode.SYSTEM_ERROR, "审核图片失败");
    }

    /**
     * 填充审核参数
     *
     * @param picture 图片
     * @param loginUser 登录用户
     */
    @Override
    public void fillReviewParams(Picture picture, User loginUser) {
        if (userService.isAdmin(loginUser)) {
            // 管理员自动过审
            picture.setReviewStatus(PictureReviewStatusEnum.PASS.getValue());
            picture.setReviewMessage("管理员自动过审");
            picture.setReviewerId(loginUser.getId());
            picture.setReviewTime(new Date());
        } else if (picture.getSpaceId() == null
                || ObjUtil.equal(picture.getSpaceId(), SpaceConstant.PUBLIC_SPACE_ID)) {
            // 公共图库（spaceId 缺省或为 0），普通用户上传/编辑后待审核
            picture.setReviewStatus(PictureReviewStatusEnum.REVIEWING.getValue());
        } else {
            // 私有空间图片，自动过审
            picture.setReviewStatus(PictureReviewStatusEnum.PASS.getValue());
            picture.setReviewMessage("空间图片自动过审");
        }
    }

    @Override
    public Integer uploadPictureByBatch(PictureUploadByBatchRequest pictureUploadByBatchRequest, User loginUser) {
        ThrowUtils.throwIf(pictureUploadByBatchRequest == null, ErrorCode.PARAMS_ERROR);
        // 批量设置的分类、标签（选填）
        String category = StrUtil.trimToNull(pictureUploadByBatchRequest.getCategory());
        List<String> tags = parseBatchTags(pictureUploadByBatchRequest.getTags());
        String searchText = StrUtil.trimToNull(pictureUploadByBatchRequest.getSearchText());
        String namePrefix = StrUtil.trimToNull(pictureUploadByBatchRequest.getNamePrefix());
        // 预览后确认上传：直接上传用户选中的原图链接
        List<String> urlList = pictureUploadByBatchRequest.getUrlList();
        if (CollUtil.isNotEmpty(urlList)) {
            List<String> targetUrls = normalizeBatchUrls(urlList);
            if (StrUtil.isBlank(namePrefix)) {
                namePrefix = StrUtil.blankToDefault(searchText, "batch");
            }
            return uploadBatchUrls(targetUrls, namePrefix, category, tags, loginUser);
        }
        // 直接搜索抓取上传
        ThrowUtils.throwIf(StrUtil.isBlank(searchText), ErrorCode.PARAMS_ERROR, "搜索关键词不能为空");
        Integer count = pictureUploadByBatchRequest.getCount();
        ThrowUtils.throwIf(count == null || count < 1 || count > 30, ErrorCode.PARAMS_ERROR, "数量必须在1~30之间");
        Integer startIndex = pictureUploadByBatchRequest.getStartIndex();
        if (startIndex == null) {
            startIndex = 0;
        }
        ThrowUtils.throwIf(startIndex < 0, ErrorCode.PARAMS_ERROR, "起始下标不能小于0");
        ThrowUtils.throwIf(startIndex + count > BATCH_MAX_RANGE, ErrorCode.PARAMS_ERROR, "起始下标与数量之和不能超过" + BATCH_MAX_RANGE);
        if (StrUtil.isBlank(namePrefix)) {
            namePrefix = searchText;
        }
        // 翻页抓取原图链接（按原图链接去重），跳过前 startIndex 张后从指定下标开始上传
        List<BingImageItem> candidates = new ArrayList<>();
        Set<String> seenUrls = new HashSet<>();
        int rawParsedCount = 0;
        int pageCount = 0;
        int nextCandidateIndex = startIndex;
        boolean exhausted = false;
        int uploadedCount = 0;
        while (uploadedCount < count) {
            // 候选链接不足时继续翻页抓取
            while (nextCandidateIndex >= candidates.size() && !exhausted && pageCount < BATCH_MAX_PAGES) {
                BingImagePage page = fetchBingImagePage(searchText, rawParsedCount + 1);
                pageCount++;
                if (page == null || page.rawCount() == 0) {
                    exhausted = true;
                    break;
                }
                rawParsedCount += page.rawCount();
                int addedCount = 0;
                for (BingImageItem item : page.items()) {
                    if (seenUrls.add(item.url())) {
                        candidates.add(item);
                        addedCount++;
                    }
                }
                // 本页没有新增链接，后续翻页也不会再新增，提前结束
                if (addedCount == 0) {
                    exhausted = true;
                    break;
                }
            }
            if (nextCandidateIndex >= candidates.size()) {
                break;
            }
            // 从起始下标开始依次上传原图，失败的链接跳过并继续向后补足
            BingImageItem item = candidates.get(nextCandidateIndex++);
            if (uploadBatchPicture(item.url(), namePrefix + "_" + (uploadedCount + 1), category, tags, loginUser)) {
                uploadedCount++;
            }
        }
        return uploadedCount;
    }

    @Override
    public List<BatchImagePreviewVO> previewPictureByBatch(PictureUploadByBatchRequest pictureUploadByBatchRequest) {
        ThrowUtils.throwIf(pictureUploadByBatchRequest == null, ErrorCode.PARAMS_ERROR);
        String searchText = pictureUploadByBatchRequest.getSearchText();
        Integer count = pictureUploadByBatchRequest.getCount();
        Integer startIndex = pictureUploadByBatchRequest.getStartIndex();
        ThrowUtils.throwIf(StrUtil.isBlank(searchText), ErrorCode.PARAMS_ERROR, "搜索关键词不能为空");
        ThrowUtils.throwIf(count == null || count < 1 || count > 30, ErrorCode.PARAMS_ERROR, "数量必须在1~30之间");
        if (startIndex == null) {
            startIndex = 0;
        }
        ThrowUtils.throwIf(startIndex < 0, ErrorCode.PARAMS_ERROR, "起始下标不能小于0");
        int targetSize = startIndex + count;
        ThrowUtils.throwIf(targetSize > BATCH_MAX_RANGE, ErrorCode.PARAMS_ERROR, "起始下标与数量之和不能超过" + BATCH_MAX_RANGE);
        // 翻页抓取原图链接，直到收集到 startIndex + count 张或翻页次数用尽
        List<BingImageItem> candidates = new ArrayList<>();
        Set<String> seenUrls = new HashSet<>();
        int rawParsedCount = 0;
        int pageCount = 0;
        boolean exhausted = false;
        while (candidates.size() < targetSize && !exhausted && pageCount < BATCH_MAX_PAGES) {
            BingImagePage page = fetchBingImagePage(searchText, rawParsedCount + 1);
            pageCount++;
            if (page == null || page.rawCount() == 0) {
                exhausted = true;
                break;
            }
            rawParsedCount += page.rawCount();
            int addedCount = 0;
            for (BingImageItem item : page.items()) {
                if (seenUrls.add(item.url())) {
                    candidates.add(item);
                    addedCount++;
                }
            }
            if (addedCount == 0) {
                exhausted = true;
            }
        }
        List<BatchImagePreviewVO> previewList = new ArrayList<>();
        int end = Math.min(targetSize, candidates.size());
        for (int i = startIndex; i < end; i++) {
            BingImageItem item = candidates.get(i);
            BatchImagePreviewVO vo = new BatchImagePreviewVO();
            vo.setIndex(i);
            vo.setUrl(item.url());
            vo.setThumbUrl(item.thumbUrl());
            previewList.add(vo);
        }
        return previewList;
    }

    /**
     * 解析批量设置的标签
     */
    private List<String> parseBatchTags(List<String> tags) {
        if (CollUtil.isEmpty(tags)) {
            return null;
        }
        List<String> result = tags.stream()
                .filter(StrUtil::isNotBlank)
                .map(String::trim)
                .distinct()
                .collect(Collectors.toList());
        return result.isEmpty() ? null : result;
    }

    /**
     * 校验并规范化预览后确认上传的 URL 列表
     */
    private List<String> normalizeBatchUrls(List<String> urlList) {
        List<String> urls = urlList.stream()
                .filter(StrUtil::isNotBlank)
                .map(String::trim)
                .distinct()
                .collect(Collectors.toList());
        ThrowUtils.throwIf(urls.isEmpty() || urls.size() > 30, ErrorCode.PARAMS_ERROR, "图片数量必须在1~30之间");
        for (String url : urls) {
            ThrowUtils.throwIf(url.length() > 1024, ErrorCode.PARAMS_ERROR, "图片链接过长");
            ThrowUtils.throwIf(!isHttpUrl(url), ErrorCode.PARAMS_ERROR, "图片链接仅支持http或https协议");
        }
        return urls;
    }

    /**
     * 上传指定的批量图片链接，单张失败跳过
     */
    private int uploadBatchUrls(List<String> urls, String namePrefix, String category, List<String> tags, User loginUser) {
        int uploadedCount = 0;
        for (String fileUrl : urls) {
            if (uploadBatchPicture(fileUrl, namePrefix + "_" + (uploadedCount + 1), category, tags, loginUser)) {
                uploadedCount++;
            }
        }
        return uploadedCount;
    }

    /**
     * 上传单张批量图片到公共图库
     */
    private boolean uploadBatchPicture(String fileUrl, String name, String category, List<String> tags, User loginUser) {
        PictureUploadRequest pictureUploadRequest = new PictureUploadRequest();
        pictureUploadRequest.setName(name);
        pictureUploadRequest.setUrl(fileUrl);
        pictureUploadRequest.setCategory(category);
        pictureUploadRequest.setTags(tags);
        // 只能批量上传公共空间
        pictureUploadRequest.setSpaceId(SpaceConstant.PUBLIC_SPACE_ID);
        try {
            PictureVO pictureVO = uploadPicture(fileUrl, pictureUploadRequest, loginUser);
            log.info("上传图片成功，新图片id为：{}", pictureVO.getId());
            return true;
        } catch (Exception e) {
            log.error("上传图片失败，链接为：{}", fileUrl, e);
            return false;
        }
    }

    /**
     * 抓取 Bing 图片搜索异步接口的一页结果
     * 优先从 a.iusc 的 m 属性 JSON 中解析原图链接（murl）和缩略图链接（turl），
     * 解析不到时退回 img.mimg 的 data-src / src
     *
     * @param searchText 搜索关键词
     * @param first      Bing 结果起始序号（1-based）
     * @return 本页解析结果；请求或解析失败返回 null
     */
    private BingImagePage fetchBingImagePage(String searchText, int first) {
        String fetchUrl = String.format("https://cn.bing.com/images/async?q=%s&mmasync=1&first=%d", searchText, first);
        Document document;
        try {
            document = Jsoup.connect(fetchUrl).get();
        } catch (IOException e) {
            log.error("获取网页失败，关键词：{}，first：{}", searchText, first, e);
            return null;
        }
        Element div = document.getElementsByClass("dgControl").first();
        if (div == null) {
            log.error("获取元素失败，关键词：{}，first：{}", searchText, first);
            return null;
        }
        Elements iuscElements = div.select("a.iusc");
        Elements imgElementList = div.select("img.mimg");
        int rawCount = iuscElements.isEmpty() ? imgElementList.size() : iuscElements.size();
        List<BingImageItem> items = new ArrayList<>();
        for (Element iuscElement : iuscElements) {
            String murl = null;
            String turl = null;
            String m = iuscElement.attr("m");
            if (StrUtil.isNotBlank(m)) {
                try {
                    JSONObject json = JSONUtil.parseObj(m);
                    murl = json.getStr("murl");
                    turl = json.getStr("turl");
                } catch (Exception e) {
                    log.warn("解析 Bing 图片结果失败：{}", m);
                }
            }
            Element imgElement = iuscElement.selectFirst("img.mimg");
            if (imgElement != null) {
                if (StrUtil.isBlank(turl)) {
                    turl = firstNonBlank(imgElement.attr("data-src"), imgElement.attr("src"));
                }
                if (StrUtil.isBlank(murl)) {
                    murl = firstNonBlank(imgElement.attr("data-src"), imgElement.attr("src"));
                }
            }
            if (StrUtil.isBlank(murl) || !isHttpUrl(murl)) {
                log.info("原图链接为空或非法，已跳过：{}", murl);
                continue;
            }
            if (StrUtil.isBlank(turl)) {
                turl = murl;
            }
            items.add(new BingImageItem(murl, turl));
        }
        // 兜底：页面结构中没有 a.iusc 时，退回 img.mimg
        if (iuscElements.isEmpty()) {
            for (Element imgElement : imgElementList) {
                String fileUrl = firstNonBlank(imgElement.attr("data-src"), imgElement.attr("src"));
                if (StrUtil.isBlank(fileUrl) || !isHttpUrl(fileUrl)) {
                    continue;
                }
                items.add(new BingImageItem(fileUrl, fileUrl));
            }
        }
        return new BingImagePage(rawCount, items);
    }

    /**
     * 取第一个非空白字符串
     */
    private String firstNonBlank(String... values) {
        for (String value : values) {
            if (StrUtil.isNotBlank(value)) {
                return value;
            }
        }
        return null;
    }

    /**
     * 是否为 http/https 链接
     */
    private boolean isHttpUrl(String url) {
        return url != null && (url.startsWith("http://") || url.startsWith("https://"));
    }

    /**
     * Bing 图片搜索单条结果
     *
     * @param url      原图链接（用于上传）
     * @param thumbUrl 缩略图链接（用于预览展示）
     */
    private record BingImageItem(String url, String thumbUrl) {
    }

    /**
     * Bing 图片搜索单页解析结果
     *
     * @param rawCount 本页解析到的结果原始条数（用于推进翻页）
     * @param items    本页有效图片结果
     */
    private record BingImagePage(int rawCount, List<BingImageItem> items) {
    }

    @Override
    public void clearPictureFile(Picture oldPicture) {
        // 交由独立 Bean 异步清理（经 Spring 代理，@Async 才会生效）
        pictureFileCleaner.clearPictureFile(oldPicture);
    }

    @Override
    public void checkPictureAuth(Picture picture, User loginUser) {
        this.checkPictureAuth(picture, loginUser, SpaceUserPermissionConstant.PICTURE_EDIT);
    }

    @Override
    public List<ImageSearchResult> searchPictureByPicture(SearchPictureByPictureRequest searchPictureByPictureRequest) {
        // 获取图片id
        Long pictureId = searchPictureByPictureRequest.getPictureId();
        ThrowUtils.throwIf(pictureId == null, ErrorCode.PARAMS_ERROR, "图片id为空");
        // 获取图片对象
        Picture picture = this.getPictureById(pictureId);
        ThrowUtils.throwIf(picture == null, ErrorCode.NOT_FOUND_ERROR, "图片不存在");
        // 调用图片搜索接口
        return ImageSearchApiFacade.searchImage(picture.getUrl());
    }

    @Override
    public List<PictureVO> searchPictureByColor(SearchPictureByColorRequest searchPictureByColorRequest, User loginUser) {
        // 校验参数
        Long spaceId = searchPictureByColorRequest.getSpaceId();
        String picColor = searchPictureByColorRequest.getPicColor();
        ThrowUtils.throwIf(ObjUtil.equal(spaceId, SpaceConstant.PUBLIC_SPACE_ID) || StrUtil.isBlank(picColor), ErrorCode.PARAMS_ERROR, "参数不可为空");
        ThrowUtils.throwIf(loginUser == null, ErrorCode.NO_AUTH_ERROR, "用户未登录");
        // 校验空间权限
        Space space = spaceService.getById(spaceId);
        ThrowUtils.throwIf(space == null, ErrorCode.NOT_FOUND_ERROR, "空间不存在");
        ThrowUtils.throwIf(!space.getUserId().equals(loginUser.getId()), ErrorCode.NO_AUTH_ERROR, "无权限访问");
        // 查询所有图片主色调
        List<Picture> pictureList = this.lambdaQuery()
                .eq(Picture::getSpaceId, spaceId)
                .isNotNull(Picture::getPicColor)
                .list();
        // 没有图片返回空列表
        if (pictureList.isEmpty()) {
            return new ArrayList<>();
        }
        // 转化Color对象
        Color targetColor = Color.decode(picColor);
        // 计算相似度并排序
        List<PictureVO> sortedPictures = pictureList.stream()
                .sorted(Comparator.comparingDouble(picture -> {
                    // 计算相似度
                    String hexColor = picture.getPicColor();
                    // 主色调字段为空的图片排到最后
                    if (StrUtil.isBlank(hexColor)) {
                        return Double.MAX_VALUE;
                    }
                    Color pictureColor = Color.decode(hexColor);
                    return -ColorUtil.calculateSimilarity(targetColor, pictureColor);
                }))
                .limit(10)
                .map(PictureVO::objToVo)
                .toList();
        // 返回结果
        return sortedPictures;
    }

    @Override
    public void editPictureByBatch(PictureEditByBatchRequest pictureEditByBatchRequest, User loginUser) {
        // 参数校验
        List<Long> pictureIdList = pictureEditByBatchRequest.getPictureIdList();
        Long spaceId = pictureEditByBatchRequest.getSpaceId();
        String category = pictureEditByBatchRequest.getCategory();
        List<String> tags = pictureEditByBatchRequest.getTags();
        ThrowUtils.throwIf(
                CollUtil.isEmpty(pictureIdList) ||
                        StrUtil.isBlank(category) ||
                        CollUtil.isEmpty(tags),
                ErrorCode.PARAMS_ERROR
        );
        ThrowUtils.throwIf(loginUser == null, ErrorCode.NO_AUTH_ERROR);
        boolean isPublic = ObjUtil.equal(spaceId, SpaceConstant.PUBLIC_SPACE_ID);
        if (isPublic) {
            // 公共图库：仅管理员可批量编辑
            ThrowUtils.throwIf(!userService.isAdmin(loginUser), ErrorCode.NO_AUTH_ERROR, "仅管理员可编辑公共图库图片");
        } else {
            // 空间权限校验
            Space space = spaceService.getById(spaceId);
            ThrowUtils.throwIf(space == null, ErrorCode.NOT_FOUND_ERROR, "空间不存在");
            ThrowUtils.throwIf(!space.getUserId().equals(loginUser.getId()), ErrorCode.NO_AUTH_ERROR, "无权限访问");
        }
        // 判断图片是否存在（仅选择需要字段）
        List<Picture> pictureList = this.lambdaQuery()
                .select(Picture::getId, Picture::getSpaceId)
                .eq(Picture::getSpaceId, spaceId)
                .in(Picture::getId, pictureIdList)
                .list();
        ThrowUtils.throwIf(CollUtil.isEmpty(pictureList), ErrorCode.NOT_FOUND_ERROR, "图片不存在");
        // 更新分类和标签
        pictureList.forEach(picture -> {
            if (StrUtil.isNotBlank(category)) {
                picture.setCategory(category);
            }
            if (CollUtil.isNotEmpty(tags)) {
                picture.setTags(JSONUtil.toJsonStr(tags));
            }
        });
        // 批量重命名
        String nameRule = pictureEditByBatchRequest.getNameRule();
        renameWithRule(pictureList, nameRule);
        // 操作数据库
        ThrowUtils.throwIf(!this.updateBatchById(pictureList), ErrorCode.OPERATION_ERROR, "批量编辑失败");
    }

    @Override
    public CreateOutPaintingTaskResponse createPictureOutPaintingTask(CreatePictureOutPaintingTaskRequest createPictureOutPaintingTaskRequest, User loginUser) {
        // 获取图片信息
        Long pictureId = createPictureOutPaintingTaskRequest.getPictureId();
        Picture picture = this.getPictureById(pictureId);
        ThrowUtils.throwIf(picture == null, ErrorCode.NOT_FOUND_ERROR, "图片不存在");
        // 权限校验
//        checkPictureAuth(picture, loginUser); // 已经使用注解鉴权
        // 图片地址校验
        String imageUrl = normalizeImageUrl(picture.getUrl());
        ThrowUtils.throwIf(StrUtil.isBlank(imageUrl), ErrorCode.OPERATION_ERROR, "图片地址为空，无法扩图");
        // 构造扩图任务请求（万相通用图像编辑：function=expand 表示扩图）
        CreateOutPaintingTaskRequest taskRequest = new CreateOutPaintingTaskRequest();
        CreateOutPaintingTaskRequest.Input input = new CreateOutPaintingTaskRequest.Input();
        input.setPrompt(DEFAULT_OUT_PAINTING_PROMPT);
        input.setBaseImageUrl(imageUrl);
        taskRequest.setInput(input);
        taskRequest.setParameters(buildOutPaintingParameters(createPictureOutPaintingTaskRequest.getParameters()));
        // 创建任务
        return aliYunAiApi.createOutPaintingTask(taskRequest);
    }

    /**
     * 校验图片权限
     * @param picture 图片
     * @param loginUser 登录用户
     * @param permission 所需权限（公共图库可忽略）
     */
    private void checkPictureAuth(Picture picture, User loginUser, String permission) {
        Long spaceId = picture.getSpaceId();
        Long loginUserId = loginUser.getId();
        if (ObjUtil.equal(spaceId, SpaceConstant.PUBLIC_SPACE_ID)) {
            // 公共图库，仅本人和管理员可操作
            ThrowUtils.throwIf(
                    !loginUserId.equals(picture.getUserId()) &&
                            !userService.isAdmin(loginUser),
                    ErrorCode.NO_AUTH_ERROR, "无权限操作"
            );
            return;
        }
        // 空间图片权限校验：按空间角色判断，私有空间=主人/系统管理员，团队空间=对应权限
        Space space = spaceService.getById(spaceId);
        ThrowUtils.throwIf(space == null, ErrorCode.NOT_FOUND_ERROR, "空间不存在");
        List<String> permissionList = spaceUserAuthManager.getPermissionList(space, loginUser);
        ThrowUtils.throwIf(
                !permissionList.contains(permission),
                ErrorCode.NO_AUTH_ERROR, "无权限操作"
        );
    }

    /**
     * 构造扩图参数：前端横纵缩放倍数映射为四方向扩展比例（万相 expand 取值范围[1.0, 2.0]）
     * @param parameters 前端扩图参数
     * @return 万相扩图参数
     */
    private CreateOutPaintingTaskRequest.Parameters buildOutPaintingParameters(PictureOutPaintingParameters parameters) {
        float xScale = normalizeScale(parameters == null ? null : parameters.getXScale());
        float yScale = normalizeScale(parameters == null ? null : parameters.getYScale());
        CreateOutPaintingTaskRequest.Parameters apiParameters = new CreateOutPaintingTaskRequest.Parameters();
        apiParameters.setLeftScale(xScale);
        apiParameters.setRightScale(xScale);
        apiParameters.setTopScale(yScale);
        apiParameters.setBottomScale(yScale);
        return apiParameters;
    }

    /**
     * 缩放倍数归一化：为空默认 1.5，并限制在[1.0, 2.0]
     * @param scale 前端传入倍数
     * @return 合法倍数
     */
    private float normalizeScale(Float scale) {
        if (scale == null || !Float.isFinite(scale)) {
            return 1.5f;
        }
        return Math.min(Math.max(scale, 1.0f), 2.0f);
    }

    /**
     * 规范化图片地址：去除首尾空白，折叠域名后的重复斜杠（如 https://host//xxx.webp）
     * @param url 图片地址
     * @return 规范化后的地址
     */
    private String normalizeImageUrl(String url) {
        if (StrUtil.isBlank(url)) {
            return url;
        }
        return url.trim().replaceAll("(?<=[^:])/{2,}", "/");
    }

    /**
     * 根据规则重命名图片
     * @param pictureList 图片列表
     * @param nameRule 重命名规则（名称{序号}）
     */
    private void renameWithRule(List<Picture> pictureList, String nameRule) {
        if (StrUtil.isBlank(nameRule)) {
            return;
        }
        int i = 1;
        try {
            for (Picture picture : pictureList) {
                String newName = nameRule.replaceAll("\\{序号}", String.valueOf(i++));
                picture.setName(newName);
            }
        } catch (Exception e) {
            log.error("名称解析错误", e);
            throw new BusinessException(ErrorCode.OPERATION_ERROR, "名称解析错误");
        }
    }
}
