package com.ylh.picturego.manager;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.io.FileUtil;
import cn.hutool.core.util.StrUtil;
import com.qcloud.cos.COSClient;
import com.qcloud.cos.model.COSObject;
import com.qcloud.cos.model.GetObjectRequest;
import com.qcloud.cos.model.PutObjectRequest;
import com.qcloud.cos.model.PutObjectResult;
import com.qcloud.cos.model.ciModel.persistence.CIObject;
import com.qcloud.cos.model.ciModel.persistence.PicOperations;
import com.ylh.picturego.config.CosClientConfig;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.File;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 通用上传/下载
 */
@Slf4j
@Component
public class CosManager {

    @Resource
    private CosClientConfig cosClientConfig;

    @Resource
    private COSClient cosClient;

    /**
     * 上传文件对象
     *
     * @param key  对象键
     * @param file 文件
     * @return 上传结果
     */
    public PutObjectResult uploadObject(String key, File file) {
        // 指定上传桶、对象键和文件
        return cosClient.putObject(new PutObjectRequest(cosClientConfig.getBucket(), key, file));
    }

    /**
     * 下载对象
     *
     * @param key 对象键
     * @return 下载结果
     */
    public COSObject downloadObject(String key) {
        return cosClient.getObject(new GetObjectRequest(cosClientConfig.getBucket(), key));
    }

    /**
     * 上传并解析图片信息
     *
     * @param key  对象键
     * @param file 文件
     * @return 上传结果
     */
    public PutObjectResult putPictureObject(String key, File file) {
        // 指定上传桶、对象键和文件
        PutObjectRequest putObjectRequest = new PutObjectRequest(cosClientConfig.getBucket(), key, file);
        // 解析/处理图片
        PicOperations picOperations = new PicOperations();
        picOperations.setIsPicInfo(1); // 1-返回图片信息
        // 图片处理规则列表
        List<PicOperations.Rule> rules = new ArrayList<>();
        // 转换图片格式
        String webpKey = FileUtil.mainName(key) + ".webp";
        PicOperations.Rule compressRule = new PicOperations.Rule();
        compressRule.setFileId(webpKey);
        compressRule.setBucket(cosClientConfig.getBucket());
        compressRule.setRule("imageMogr2/format/webp");
        rules.add(compressRule);
        // 缩略图处理，只对大于20K的图片处理
        if (file.length() > 20 * 1024) {
            PicOperations.Rule thumbnailRule = new PicOperations.Rule();
            String thumbnailKey = FileUtil.mainName(key) + "_thumbnail." + FileUtil.extName(key);
            thumbnailRule.setFileId(thumbnailKey);
            thumbnailRule.setBucket(cosClientConfig.getBucket());
            thumbnailRule.setRule(String.format("imageMogr2/thumbnail/%sx%s", 256, 256)); // 设定尺寸大于原图尺寸时，不作处理
            rules.add(thumbnailRule);
        }
        // 应用规则列表
        picOperations.setRules(rules);
        // 构造处理参数
        putObjectRequest.setPicOperations(picOperations);
        PutObjectResult putObjectResult = cosClient.putObject(putObjectRequest);
        // 图片处理（压缩/缩略图）已随本次上传同步生成，原始上传对象不再被任何记录引用，清理掉避免对象存储泄漏
        cleanupOriginalObject(key, putObjectResult);
        return putObjectResult;
    }

    /**
     * 清理上传时产生的原始图片对象
     * <p>若对象存储的图片处理返回了处理结果，原始对象就不在数据库记录中，直接删除；
     * 若原始 key 被处理结果复用（例如原图本身就是 webp），则保留。</p>
     *
     * @param originalKey     原始上传对象键
     * @param putObjectResult 上传结果
     */
    private void cleanupOriginalObject(String originalKey, PutObjectResult putObjectResult) {
        try {
            if (putObjectResult == null
                    || putObjectResult.getCiUploadResult() == null
                    || putObjectResult.getCiUploadResult().getProcessResults() == null) {
                return;
            }
            List<CIObject> objectList = putObjectResult.getCiUploadResult().getProcessResults().getObjectList();
            if (objectList == null || objectList.isEmpty()) {
                // 没有图片处理结果时，原始对象就是数据库最终记录的图片，不能删除
                return;
            }
            // 处理结果中存在与原始 key 相同的对象（如原图本身就是 webp），说明原始对象被复用，不能删除
            boolean originalKeyReused = objectList.stream()
                    .anyMatch(object -> originalKey.equals(object.getKey()));
            if (originalKeyReused) {
                return;
            }
            deleteObjectByKey(originalKey);
            log.info("已清理上传产生的原始图片对象，key: {}", originalKey);
        } catch (Exception e) {
            // 清理失败不影响上传主流程
            log.warn("清理上传产生的原始图片对象失败，key: {}", originalKey, e);
        }
    }

    /**
     * 根据对象键删除对象
     *
     * @param key 对象键
     */
    public void deleteObjectByKey(String key) {
        if (StrUtil.isBlank(key)) {
            return;
        }
        cosClient.deleteObject(cosClientConfig.getBucket(), key);
    }

    /**
     * 根据url删除对象
     * <p>图片URL可能来自当前配置的访问域名，也可能来自历史遗留的 COS 默认域名，
     * 因此按「主机名是否属于本桶」判断，再取 URL 的 path 作为对象键。</p>
     *
     * @param url 对象url
     */
    public void deleteObjectByUrl(String url) {
        String key = resolveObjectKey(url);
        if (StrUtil.isBlank(key)) {
            return;
        }
        cosClient.deleteObject(cosClientConfig.getBucket(), key);
    }

    /**
     * 从本桶可识别的 URL 中解析对象键
     *
     * @param url 对象url
     * @return 对象键；不是本桶地址或无 path 时返回 null
     */
    private String resolveObjectKey(String url) {
        if (StrUtil.isBlank(url)) {
            return null;
        }
        URI uri;
        try {
            uri = new URI(url.trim());
        } catch (URISyntaxException e) {
            log.warn("解析对象URL失败: {}", url, e);
            return null;
        }
        String urlHost = uri.getHost();
        if (StrUtil.isBlank(urlHost) || !isOwnedHost(urlHost)) {
            return null; // 非本桶地址，跳过
        }
        String path = uri.getPath();
        if (StrUtil.isBlank(path)) {
            return null;
        }
        String key = StrUtil.removePrefix(path, "/");
        return StrUtil.isNotBlank(key) ? key : null;
    }

    /**
     * 判断主机名是否属于本桶：当前访问域名 + 历史/额外域名 + 桶的 COS 默认域名
     */
    private boolean isOwnedHost(String host) {
        Set<String> ownedHosts = new HashSet<>();
        ownedHosts.add(extractHost(cosClientConfig.getHost()));
        if (CollUtil.isNotEmpty(cosClientConfig.getExtraHosts())) {
            for (String extraHost : cosClientConfig.getExtraHosts()) {
                ownedHosts.add(extractHost(extraHost));
            }
        }
        if (StrUtil.isNotBlank(cosClientConfig.getBucket()) && StrUtil.isNotBlank(cosClientConfig.getRegion())) {
            ownedHosts.add(cosClientConfig.getBucket() + ".cos." + cosClientConfig.getRegion() + ".myqcloud.com");
        }
        return ownedHosts.stream()
                .filter(StrUtil::isNotBlank)
                .anyMatch(ownedHost -> ownedHost.equalsIgnoreCase(host));
    }

    /**
     * 从域名配置（可带协议）中提取主机名
     */
    private String extractHost(String hostOrUrl) {
        if (StrUtil.isBlank(hostOrUrl)) {
            return null;
        }
        try {
            String url = hostOrUrl.contains("://") ? hostOrUrl : "https://" + hostOrUrl;
            return new URI(url).getHost();
        } catch (URISyntaxException e) {
            return null;
        }
    }
}
