package com.uuorb.journal.mapper;

import com.uuorb.journal.model.Config;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface SystemMapper {
    @Select("SELECT * FROM system_config WHERE  user_id = 'system'")
    List<Config> getAllSystemConfig();

    @Select("""
            SELECT value
            FROM system_config
            WHERE user_id = #{userId} AND `key` = #{key}
            LIMIT 1
            """)
    String getUserConfigValue(
            @Param("userId") String userId,
            @Param("key") String key
    );

    @Insert("""
            INSERT INTO system_config(user_id, `key`, value)
            VALUES(#{userId}, #{key}, #{value})
            ON DUPLICATE KEY UPDATE value = #{value}
            """)
    int upsertUserConfig(
            @Param("userId") String userId,
            @Param("key") String key,
            @Param("value") String value
    );
}
