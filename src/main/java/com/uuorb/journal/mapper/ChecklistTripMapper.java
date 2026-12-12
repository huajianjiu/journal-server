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

    ChecklistTrip selectByIdAndUserIdForUpdate(
            @Param("id") Integer id,
            @Param("userId") String userId
    );

    Integer lockUserRow(@Param("userId") String userId);

    int countActiveByUserId(@Param("userId") String userId);

    int insert(ChecklistTrip trip);

    int updateNameByIdAndUserId(
            @Param("id") Integer id,
            @Param("userId") String userId,
            @Param("name") String name
    );

    int clearCurrentByUserId(@Param("userId") String userId);

    int setCurrentByIdAndUserId(
            @Param("id") Integer id,
            @Param("userId") String userId
    );

    int softDeleteByIdAndUserId(
            @Param("id") Integer id,
            @Param("userId") String userId
    );
}
