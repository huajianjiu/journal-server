package com.uuorb.journal.mapper;

import com.uuorb.journal.model.ChecklistTripItem;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface ChecklistTripItemMapper {

    List<ChecklistTripItem> selectByTripId(@Param("tripId") Integer tripId);

    List<ChecklistTripItem> selectByTripIdForUpdate(@Param("tripId") Integer tripId);

    ChecklistTripItem selectByIdAndUserId(
            @Param("id") Integer id,
            @Param("userId") String userId
    );

    int insert(ChecklistTripItem item);

    int updateByIdAndUserId(
            @Param("item") ChecklistTripItem item,
            @Param("userId") String userId
    );

    int togglePackedByIdAndUserId(
            @Param("id") Integer id,
            @Param("userId") String userId,
            @Param("isPacked") Boolean isPacked
    );

    int softDeleteMissing(
            @Param("tripId") Integer tripId,
            @Param("userId") String userId,
            @Param("keepIds") List<Integer> keepIds
    );

    int softDeleteByTripIdAndUserId(
            @Param("tripId") Integer tripId,
            @Param("userId") String userId
    );
}
