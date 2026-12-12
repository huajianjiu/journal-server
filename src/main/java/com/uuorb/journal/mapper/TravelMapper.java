package com.uuorb.journal.mapper;

import com.uuorb.journal.model.Travel;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface TravelMapper {

    List<Travel> selectByUserId(@Param("userId") String userId);

    Travel selectByIdAndUserId(
            @Param("id") Integer id,
            @Param("userId") String userId
    );

    int insert(Travel travel);

    int updateByIdAndUserId(Travel travel);

    int softDeleteByIdAndUserId(
            @Param("id") Integer id,
            @Param("userId") String userId
    );

    Integer selectMaxIndexOrder(@Param("userId") String userId);

    List<Integer> selectActiveIdsForUpdate(@Param("userId") String userId);

    int updateOrder(
            @Param("userId") String userId,
            @Param("items") List<Travel> items
    );
}
