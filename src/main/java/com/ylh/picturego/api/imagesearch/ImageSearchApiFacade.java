package com.ylh.picturego.api.imagesearch;

import cn.hutool.core.util.StrUtil;
import com.ylh.picturego.api.imagesearch.model.ImageSearchResult;
import com.ylh.picturego.api.imagesearch.sub.GetImageFirstUrlApi;
import com.ylh.picturego.api.imagesearch.sub.GetImageListApi;
import com.ylh.picturego.api.imagesearch.sub.GetImagePageUrlApi;
import lombok.extern.slf4j.Slf4j;

import java.util.Collections;
import java.util.List;

@Slf4j
public class ImageSearchApiFacade {

    public static List<ImageSearchResult> searchImage(String imageUrl) {
        String imagePageUrl = GetImagePageUrlApi.getImagePageUrl(imageUrl);
        String imageFirstUrl = GetImageFirstUrlApi.getImageFirstUrl(imagePageUrl);
        // 百度未返回相似图片时页面里没有 firstUrl，按无搜索结果处理
        if (StrUtil.isBlank(imageFirstUrl)) {
            log.warn("百度搜图未返回相似图片, imagePageUrl={}", imagePageUrl);
            return Collections.emptyList();
        }
        List<ImageSearchResult> imageList = GetImageListApi.getImageList(imageFirstUrl);
        return imageList;
    }

}
