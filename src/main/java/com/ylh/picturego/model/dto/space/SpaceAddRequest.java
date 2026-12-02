package com.ylh.picturego.model.dto.space;

import lombok.Data;

import java.io.Serializable;

/**
 * 空间创建请求
 */
@Data
public class SpaceAddRequest implements Serializable {

    /**
     * 空间名称
     */
    private String spaceName;

    /**
     * 空间级别
     */
    private Integer spaceLevel;

    /**
     * 空间类型：0-个人空间，1-团队空间
     */
    private Integer spaceType;

    private static final long serialVersionUID = 1L;
}
