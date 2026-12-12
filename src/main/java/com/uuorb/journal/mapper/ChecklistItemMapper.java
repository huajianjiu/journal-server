package com.uuorb.journal.mapper;

import com.uuorb.journal.model.ChecklistItem;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface ChecklistItemMapper {

    List<ChecklistItem> selectByUserId(@Param("userId") String userId);

    ChecklistItem selectByIdAndUserId(
            @Param("id") Integer id,
            @Param("userId") String userId
    );

    int insert(ChecklistItem item);

    int updateByIdAndUserId(ChecklistItem item);

    int softDeleteByIdAndUserId(
            @Param("id") Integer id,
            @Param("userId") String userId
    );
}
