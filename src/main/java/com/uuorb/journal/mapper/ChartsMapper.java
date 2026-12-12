package com.uuorb.journal.mapper;

import com.uuorb.journal.controller.vo.ChartsDataNode;
import com.uuorb.journal.controller.vo.DailyStatsNode;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface ChartsMapper {

    List<ChartsDataNode> queryWeekly(String activityId);
    List<ChartsDataNode> queryWeeklyIncome(String activityId);

    List<ChartsDataNode> queryGroupByType(String activityId);

    List<ChartsDataNode> queryLastWeek(String activityId);

    List<DailyStatsNode> queryCalendar(
            @Param("activityId") String activityId,
            @Param("startTime") LocalDateTime startTime,
            @Param("endTime") LocalDateTime endTime
    );
}
