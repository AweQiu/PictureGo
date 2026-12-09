package com.ylh.picturego.manager.sharding;

import cn.hutool.core.util.ObjUtil;
import com.ylh.picturego.constant.SpaceConstant;
import org.apache.shardingsphere.sharding.api.sharding.standard.PreciseShardingValue;
import org.apache.shardingsphere.sharding.api.sharding.standard.RangeShardingValue;
import org.apache.shardingsphere.sharding.api.sharding.standard.StandardShardingAlgorithm;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Properties;

/**
 * 图片分表算法
 */
public class PictureShardingAlgorithm implements StandardShardingAlgorithm<Long> {

    /**
     * 根据精确查询进行分片（单个空间id）
     * @param availableTargetNames 分表集合
     * @param preciseShardingValue 精确查询参数
     * @return 分表集合
     */
    @Override
    public String doSharding(Collection<String> availableTargetNames, PreciseShardingValue<Long> preciseShardingValue) {
        Long spaceId = preciseShardingValue.getValue();
        String logicTableName = preciseShardingValue.getLogicTableName();
        // spaceId 为 null 表示查询所有图片
        if (ObjUtil.equal(spaceId, SpaceConstant.PUBLIC_SPACE_ID)) {
            return logicTableName;
        }
        // 根据 spaceId 动态生成分表名
        String realTableName = "picture_" + spaceId;
        if (availableTargetNames.contains(realTableName)) {
            return realTableName;
        } else {
            return logicTableName;
        }
    }

    /**
     * 根据范围查询进行分片（多个空间id）
     * @param collection 分表集合
     * @param rangeShardingValue 范围查询参数
     * @return 分表集合
     */
    @Override
    public Collection<String> doSharding(Collection<String> collection, RangeShardingValue<Long> rangeShardingValue) {
        return new ArrayList<>();
    }

    @Override
    public void init(Properties properties) {

    }
}

