package com.ylh.picturego.manager.websocket;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONUtil;
import com.ylh.picturego.constant.PictureEditHistoryConstant;
import com.ylh.picturego.manager.websocket.model.PictureEditActionEnum;
import com.ylh.picturego.manager.websocket.model.PictureEditActionRecord;
import com.ylh.picturego.manager.websocket.model.PictureEditHistorySnapshot;
import com.ylh.picturego.model.entity.User;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 图片协同编辑历史（Redis）
 * <p>
 * 保存同一图片当前未保存编辑会话内的操作记录，供后进入协同编辑的用户重放。
 * 仅由 Disruptor 单消费线程调用，读写天然串行；Redis 异常时降级为「无历史」，不阻断协同编辑主流程。
 */
@Service
@Slf4j
public class PictureEditHistoryService {

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    /**
     * 获取某张图片的编辑历史快照
     *
     * @param pictureId 图片ID
     * @return 最新序号 + 按执行顺序排列的历史记录；Redis 异常或不存在时返回空快照
     */
    public PictureEditHistorySnapshot getHistory(Long pictureId) {
        if (pictureId == null) {
            return emptySnapshot();
        }
        try {
            List<String> rawList = stringRedisTemplate.opsForList().range(historyKey(pictureId), 0, -1);
            List<PictureEditActionRecord> history = new ArrayList<>();
            if (CollUtil.isNotEmpty(rawList)) {
                for (String raw : rawList) {
                    PictureEditActionRecord record = parseRecord(raw);
                    if (record != null) {
                        history.add(record);
                    }
                }
            }
            Integer seq = readSeq(pictureId);
            if (CollUtil.isNotEmpty(history)) {
                // 有用户加入观看时视为活跃，延长历史存活时间
                refreshExpire(pictureId);
            }
            return PictureEditHistorySnapshot.builder()
                    .seq(seq)
                    .history(history)
                    .build();
        } catch (Exception e) {
            log.warn("读取协同编辑历史失败，pictureId={}", pictureId, e);
            return emptySnapshot();
        }
    }

    /**
     * 追加一条编辑动作记录
     * <p>
     * RESET 表示回到原图，清空历史记录但序号继续递增（用于区分 RESET 前后的动作）；
     * 其他动作追加到历史末尾，并在超出上限时丢弃最早的记录。
     *
     * @param pictureId 图片ID
     * @param action    编辑动作
     * @param user      执行动作的用户
     * @return 本次动作的序号；记录失败时返回 null（调用方仍可正常广播）
     */
    public Integer append(Long pictureId, PictureEditActionEnum action, User user) {
        if (pictureId == null || action == null) {
            return null;
        }
        try {
            Long seqValue = stringRedisTemplate.opsForValue().increment(seqKey(pictureId));
            if (seqValue == null) {
                throw new IllegalStateException("Redis 自增序号返回空");
            }
            int seq = (int) Math.min(seqValue, Integer.MAX_VALUE);
            if (action == PictureEditActionEnum.RESET) {
                stringRedisTemplate.delete(historyKey(pictureId));
            } else {
                PictureEditActionRecord record = PictureEditActionRecord.builder()
                        .seq(seq)
                        .editAction(action.getValue())
                        .userId(user != null && user.getId() != null ? String.valueOf(user.getId()) : null)
                        .userName(user != null ? user.getUserName() : null)
                        .ts(System.currentTimeMillis())
                        .build();
                stringRedisTemplate.opsForList().rightPush(historyKey(pictureId), JSONUtil.toJsonStr(record));
                stringRedisTemplate.opsForList().trim(historyKey(pictureId),
                        -PictureEditHistoryConstant.EDIT_HISTORY_MAX_SIZE, -1);
            }
            refreshExpire(pictureId);
            return seq;
        } catch (Exception e) {
            log.warn("记录协同编辑历史失败，pictureId={}, action={}", pictureId, action, e);
            return null;
        }
    }

    /**
     * 清理某张图片的全部编辑历史（图片被保存/重传/扩图/删除，或最后一个编辑会话关闭时调用）
     *
     * @param pictureId 图片ID
     */
    public void clear(Long pictureId) {
        if (pictureId == null) {
            return;
        }
        try {
            stringRedisTemplate.delete(historyKey(pictureId));
            stringRedisTemplate.delete(seqKey(pictureId));
        } catch (Exception e) {
            log.warn("清理协同编辑历史失败，pictureId={}", pictureId, e);
        }
    }

    /**
     * 刷新历史与序号的过期时间（进入编辑、退出编辑等活跃操作时调用）
     *
     * @param pictureId 图片ID
     */
    public void touch(Long pictureId) {
        if (pictureId == null) {
            return;
        }
        try {
            refreshExpire(pictureId);
        } catch (Exception e) {
            log.warn("刷新协同编辑历史过期时间失败，pictureId={}", pictureId, e);
        }
    }

    private void refreshExpire(Long pictureId) {
        Duration ttl = Duration.ofMinutes(PictureEditHistoryConstant.EDIT_HISTORY_TTL_MINUTES);
        stringRedisTemplate.expire(historyKey(pictureId), ttl);
        stringRedisTemplate.expire(seqKey(pictureId), ttl);
    }

    private Integer readSeq(Long pictureId) {
        String raw = stringRedisTemplate.opsForValue().get(seqKey(pictureId));
        if (StrUtil.isBlank(raw)) {
            return 0;
        }
        try {
            long value = Long.parseLong(raw.trim());
            return (int) Math.min(Math.max(value, 0L), Integer.MAX_VALUE);
        } catch (NumberFormatException e) {
            log.warn("协同编辑历史序号格式非法，pictureId={}, seq={}", pictureId, raw);
            return 0;
        }
    }

    private PictureEditActionRecord parseRecord(String raw) {
        if (StrUtil.isBlank(raw)) {
            return null;
        }
        try {
            PictureEditActionRecord record = JSONUtil.toBean(raw, PictureEditActionRecord.class);
            if (record == null || StrUtil.isBlank(record.getEditAction())) {
                return null;
            }
            return record;
        } catch (Exception e) {
            log.warn("解析协同编辑历史记录失败，记录内容：{}", raw, e);
            return null;
        }
    }

    private PictureEditHistorySnapshot emptySnapshot() {
        return PictureEditHistorySnapshot.builder()
                .seq(0)
                .history(Collections.emptyList())
                .build();
    }

    private String historyKey(Long pictureId) {
        return PictureEditHistoryConstant.EDIT_HISTORY_KEY_PREFIX + pictureId;
    }

    private String seqKey(Long pictureId) {
        return PictureEditHistoryConstant.EDIT_SEQ_KEY_PREFIX + pictureId;
    }
}
