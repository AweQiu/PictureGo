package com.ylh.picturego.model.entity;

import com.baomidou.mybatisplus.annotation.*;

import java.io.Serializable;
import java.util.Date;
import lombok.Data;

/**
 * 空间表
 * @TableName space
 */
@TableName(value ="space")
@Data
public class Space implements Serializable {
    /**
     * 唯一标识
     */
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /**
     * 空间名称
     */
    private String spaceName;

    /**
     * 空间级别：0-普通，1-专业版，2-旗舰版
     */
    private Integer spaceLevel;

    /**
     * 空间类型：0-个人空间，1-团队空间
     */
    private Integer spaceType;

    /**
     * 空间图片最大占用空间
     */
    private Long maxSize;

    /**
     * 空间图片最大数量
     */
    private Long maxCount;

    /**
     * 当前空间图片占用空间
     */
    private Long totalSize;

    /**
     * 当前空间图片数量
     */
    private Long totalCount;

    /**
     * 创建用户id
     */
    private Long userId;

    /**
     * 创建时间
     */
    private Date createTime;

    /**
     * 编辑时间
     */
    private Date editTime;

    /**
     * 更新时间
     */
    private Date updateTime;

    /**
     * 逻辑删除
     */
    @TableLogic
    private Integer isDelete;

    @TableField(exist = false)
    private static final long serialVersionUID = 1L;
}