package com.ylh.picturego.model.vo.space.analyze;

import lombok.Builder;
import lombok.Data;

import java.io.Serializable;

/**
 * 空间资源使用情况分析响应
 */
@Data
@Builder
public class SpaceUsageAnalyzeResponse implements Serializable {

    /**
     * 已使用空间大小
     */
    private Long usedSize;

    /**
     * 总空间大小
     */
    private Long maxSize;

    /**
     * 空间使用率
     */
    private Double sizeUsageRatio;

    /**
     * 已使用文件数量
     */
    private Long usedCount;

    /**
     * 总文件数量
     */
    private Long maxCount;

    /**
     * 文件使用率
     */
    private Double countUsageRatio;

    private static final long serialVersionUID = 1L;
}
