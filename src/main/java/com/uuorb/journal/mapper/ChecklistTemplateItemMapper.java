package com.uuorb.journal.mapper;

import com.uuorb.journal.model.ChecklistTemplateItem;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface ChecklistTemplateItemMapper {

    List<ChecklistTemplateItem> selectByTemplateId(
            @Param("templateId") Integer templateId
    );

    List<ChecklistTemplateItem> selectByTemplateIdForUpdate(
            @Param("templateId") Integer templateId
    );

    ChecklistTemplateItem selectByIdAndUserId(
            @Param("id") Integer id,
            @Param("userId") String userId
    );

    int insert(ChecklistTemplateItem item);

    int updateByIdAndUserId(
            @Param("item") ChecklistTemplateItem item,
            @Param("userId") String userId
    );

    int softDeleteMissing(
            @Param("templateId") Integer templateId,
            @Param("userId") String userId,
            @Param("keepIds") List<Integer> keepIds
    );

    int softDeleteByTemplateIdAndUserId(
            @Param("templateId") Integer templateId,
            @Param("userId") String userId
    );
}
