package com.uuorb.journal.mapper;

import com.uuorb.journal.model.ExpenseCustomType;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface ExpenseTypeMapper {

    List<ExpenseCustomType> selectByUserId(@Param("userId") String userId);

    int insert(ExpenseCustomType customType);

    int softDeleteByIdAndUserId(
            @Param("id") Integer id,
            @Param("userId") String userId
    );
}
