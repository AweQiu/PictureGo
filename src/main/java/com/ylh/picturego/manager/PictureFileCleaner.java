package com.ylh.picturego.manager;

import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ylh.picturego.mapper.PictureMapper;
import com.ylh.picturego.model.entity.Picture;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

/**
 * 图片文件清理器
 * <p>独立于 PictureServiceImpl，使 @Async 经由 Spring 代理生效（避免类内自调用导致异步注解失效）。</p>
 */
@Slf4j
@Component
public class PictureFileCleaner {

    @Resource
    private PictureMapper pictureMapper;

    @Resource
    private CosManager cosManager;

    /**
     * 异步清理图片在对象存储中的文件（主图 + 缩略图）
     *
     * @param oldPicture 被删除或被替换的图片记录
     */
    @Async
    public void clearPictureFile(Picture oldPicture) {
        if (oldPicture == null) {
            return;
        }
        try {
            String pictureUrl = oldPicture.getUrl();
            if (StrUtil.isBlank(pictureUrl)) {
                return;
            }
            // 还有其它记录引用同一主图时不删除
            long count = pictureMapper.selectCount(
                    new LambdaQueryWrapper<Picture>().eq(Picture::getUrl, pictureUrl));
            if (count > 0) {
                return;
            }
            // 删除对象存储中的主图
            cosManager.deleteObjectByUrl(pictureUrl);
            // 删除对象存储中的缩略图
            String thumbnailUrl = oldPicture.getThumbnailUrl();
            if (StrUtil.isNotBlank(thumbnailUrl)) {
                cosManager.deleteObjectByUrl(thumbnailUrl);
            }
        } catch (Exception e) {
            log.error("清理图片文件失败，pictureId: {}", oldPicture.getId(), e);
        }
    }
}
