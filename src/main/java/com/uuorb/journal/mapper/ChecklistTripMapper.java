package com.uuorb.journal.mapper;

import com.uuorb.journal.model.ChecklistTrip;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface ChecklistTripMapper {

    List<ChecklistTrip> selectByUserId(@Param("userId") String userId);

    ChecklistTrip selectCurrentByUserId(@Param("userId") String userId);

    ChecklistTrip selectByIdAndUserId(
            @Param("id") Integer id,
            @Param("userId") String userId
    );

    Integer lockUserRow(@Param("userId") String userId);

    int countActiveByUserId(@Param("userId") String userId);

    int insert(ChecklistTrip trip);
}
