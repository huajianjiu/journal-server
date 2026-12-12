package com.uuorb.journal.service;

import com.uuorb.journal.mapper.ActivityMapper;
import com.uuorb.journal.mapper.UserMapper;
import com.uuorb.journal.model.Activity;
import com.uuorb.journal.model.ActivityUserRel;
import com.uuorb.journal.model.User;
import com.uuorb.journal.constant.ResultStatus;
import com.uuorb.journal.exception.CustomException;
import com.uuorb.journal.util.IDUtil;
import jakarta.annotation.Resource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Service
public class ActivityService {

    @Resource
    ActivityMapper mapper;
    @Autowired
    private UserMapper userMapper;
    @Autowired
    private UserService userService;

    @Transactional
    public Activity insert(Activity activity) throws CustomException {
        String activityId = IDUtil.activityId();
        String userId = activity.getUserId();
        userMapper.lockUserRow(userId);
        ensureActivityNameAvailable(userId, activity.getActivityName(), null);
        activity.setActivityId(activityId);
        activity.setRemainingBudget(activity.getBudget());

        // 插入一条引用
        ActivityUserRel joinQuery = ActivityUserRel.builder().userId(userId).activityId(activityId).build();
        mapper.joinActivity(joinQuery);
        mapper.insert(activity);

        // 当前账本必须指向已经成功落库的账本
        if (Boolean.TRUE.equals(activity.getActivated())) {
            mapper.updateAllInActive(activityId, userId);
            User user = User.builder().userId(userId).currentActivityId(activityId).build();
            userMapper.updateUser(user);
        }
        Activity created = mapper.queryActivityByActivityId(activityId);
        return created == null ? activity : created;
    }

    public boolean isOwnerActivity(Activity activity) {
        return mapper.isOwner(activity);
    }

    public boolean isJoinedActivity(Activity activity) {
        return mapper.isJoinedOwner(activity);
    }

    public boolean hasQueryPermission(Activity activity) {
        return isOwnerActivity(activity) || isJoinedActivity(activity);
    }

    @Transactional
    public void switchCurrentActivity(String userId, String activityId) throws CustomException {
        if (activityId == null || activityId.trim().isEmpty()) {
            throw new CustomException(ResultStatus.PRIMARY_ID_MISS);
        }

        Activity query = Activity.builder()
            .activityId(activityId)
            .userId(userId)
            .build();
        boolean owner = mapper.isOwner(query);
        boolean joined = mapper.isJoinedOwner(query);
        if (!owner && !joined) {
            throw new CustomException(ResultStatus.NOT_OWN_RESOURCE);
        }

        // activated 只表示创建者自己的默认账本；成员切换只更新 users.current_activity_id。
        mapper.updateAllInActive(activityId, userId);
        if (owner) {
            mapper.activateOwned(activityId, userId);
        }
        userMapper.updateUser(
            User.builder().userId(userId).currentActivityId(activityId).build()
        );
    }

    public List<Activity> querySelfActivityList(Activity activity) {
        List<Activity> activityList = mapper.querySelfActivityList(activity);

        for (Activity activityItem : activityList) {
            String activityId = activityItem.getActivityId();


        }

        return activityList;
    }

    public Activity queryActivityByActivityId(String activityId) {
        return mapper.queryActivityByActivityId(activityId);
    }

    public List<Activity> queryJoinedActivityList(Activity activity) {
        return mapper.queryJoinedActivityList(activity);
    }

    public List<Activity> queryAllActivityList(Activity activity) {
        List<Activity> result = new ArrayList<>(querySelfActivityList(activity));
        Set<String> activityIds = new HashSet<>();
        for (Activity item : result) {
            activityIds.add(item.getActivityId());
        }

        for (Activity item : queryJoinedActivityList(activity)) {
            if (activityIds.add(item.getActivityId())) {
                result.add(item);
            }
        }
        return result;
    }

    @Transactional
    public Integer update(Activity activity) throws CustomException {
        String activityId = activity.getActivityId();
        String userId = activity.getUserId();
        if (activity.getActivityName() != null) {
            String activityName = activity.getActivityName().trim();
            if (activityName.isEmpty()) {
                throw new CustomException(ResultStatus.PARAM_VALID);
            }
            activity.setActivityName(activityName);
            Activity existing = mapper.queryActivityByActivityId(activityId);
            boolean nameChanged = existing == null
                || existing.getActivityName() == null
                || !activityName.equals(existing.getActivityName().trim());
            if (nameChanged) {
                userMapper.lockUserRow(userId);
                ensureActivityNameAvailable(userId, activityName, activityId);
            }
        }
        // 如果设置为默认
        if (Boolean.TRUE.equals(activity.getActivated())) {
            mapper.updateAllInActive(activityId, userId);
            // 更新user中的activityId
            User user = User.builder().userId(userId).currentActivityId(activityId).build();
            userMapper.updateUser(user);
        }

        // 如果取消设置默认，则需要看一下user表里的currentActivityId，是不是当前的
        if (Boolean.FALSE.equals(activity.getActivated())) {
            User user = userService.getUserByUserId(userId);
            if (activityId.equalsIgnoreCase(user.getCurrentActivityId())) {
                userMapper.setCurrentActivityNull(userId);
            }
        }
        Integer i = mapper.updateActivity(activity);
        // 需要重新算一遍activity的余额
        refreshActivityRemainingBudget(activityId);
        return i;
    }

    public boolean isActivityNameTaken(
        String userId,
        String activityName,
        String excludeActivityId
    ) {
        return mapper.countOwnedByName(userId, activityName, excludeActivityId) > 0;
    }

    private void ensureActivityNameAvailable(
        String userId,
        String activityName,
        String excludeActivityId
    ) throws CustomException {
        if (isActivityNameTaken(userId, activityName, excludeActivityId)) {
            throw new CustomException(ResultStatus.ACTIVITY_NAME_DUPLICATE);
        }
    }

    public void joinActivity(ActivityUserRel joinQuery) {
        mapper.joinActivity(joinQuery);
    }

    public void refreshActivityRemainingBudget(String activityId) {
        mapper.refreshActivityRemainingBudget(activityId);
    }

    public Activity getCurrentActivity(String userId) {
        return mapper.getCurrentActivity(userId);
    }

    /**
     * 保留expense，用于恢复
     * @param userId
     * @param activityId
     * @return
     */
    @Transactional
    public boolean deleteActivity(String userId, String activityId) {
        List<String> affectedUserIds = mapper.lockCurrentUserIds(activityId);

        // 删除所有引用
        mapper.deleteAllRef(activityId);
        // 删除账本
        mapper.deleteActivity(activityId);

        for (String affectedUserId : affectedUserIds) {
            List<Activity> available = queryAllActivityList(
                Activity.builder().userId(affectedUserId).build()
            );
            Activity fallback = null;
            for (Activity candidate : available) {
                if (affectedUserId.equals(candidate.getUserId())
                    && Boolean.TRUE.equals(candidate.getActivated())) {
                    fallback = candidate;
                    break;
                }
            }
            if (fallback == null && !available.isEmpty()) {
                fallback = available.get(0);
            }
            if (fallback == null) {
                userMapper.setCurrentActivityNull(affectedUserId);
                continue;
            }

            mapper.updateAllInActive(fallback.getActivityId(), affectedUserId);
            if (affectedUserId.equals(fallback.getUserId())) {
                mapper.activateOwned(fallback.getActivityId(), affectedUserId);
            }
            userMapper.updateUser(
                User.builder()
                    .userId(affectedUserId)
                    .currentActivityId(fallback.getActivityId())
                    .build()
            );
        }
        return true;
    }

    public Activity searchActivity(String activityId) {
        return mapper.queryActivityByActivityId(activityId);
    }

    public void exitActivity(String activityId, String userId) {
        mapper.exitActivity(activityId,userId);
    }
}
