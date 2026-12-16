package com.ylh.picturego.constant;

/**
 * 图片协同编辑历史常量
 */
public interface PictureEditHistoryConstant {

    /**
     * 编辑历史列表 key 前缀，完整 key：picturego:edit:history:{pictureId}
     */
    String EDIT_HISTORY_KEY_PREFIX = "picturego:edit:history:";

    /**
     * 编辑动作序号 key 前缀，完整 key：picturego:edit:seq:{pictureId}
     */
    String EDIT_SEQ_KEY_PREFIX = "picturego:edit:seq:";

    /**
     * 编辑历史过期时间（分钟），从最后一次编辑/连接活动开始计时
     */
    long EDIT_HISTORY_TTL_MINUTES = 30L;

    /**
     * 每张图片最多保留的编辑动作条数，超出时丢弃最早的记录
     */
    long EDIT_HISTORY_MAX_SIZE = 500L;
}
