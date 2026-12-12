package com.uuorb.journal.mapper;

import com.uuorb.journal.model.ChecklistTemplate;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface ChecklistTemplateMapper {

    List<ChecklistTemplate> selectByUserId(@Param("userId") String userId);

    ChecklistTemplate selectByIdAndUserId(
            @Param("id") Integer id,
            @Param("userId") String userId
    );

    ChecklistTemplate selectByIdAndUserIdForUpdate(
            @Param("id") Integer id,
            @Param("userId") String userId
    );

    int insert(ChecklistTemplate template);

    int updateInfoByIdAndUserId(ChecklistTemplate template);

    int softDeleteByIdAndUserId(
            @Param("id") Integer id,
            @Param("userId") String userId
    );
}
