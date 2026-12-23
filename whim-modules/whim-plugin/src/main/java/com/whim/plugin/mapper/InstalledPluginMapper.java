package com.whim.plugin.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.whim.plugin.model.entity.InstalledPlugin;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

/**
 * @author Jince
 * @date 2026/11/30
 * @description 插件安装记录持久化。
 */
@Mapper
public interface InstalledPluginMapper extends BaseMapper<InstalledPlugin> {
    /**
     * 查询已卸载版本保留的数据归属，普通安装查询会自动排除这些逻辑删除记录。
     *
     * @param pluginId 插件标识
     * @param lock 启用和清理时锁定归属，详情页只读
     * @return 待恢复或待删除的数据归属
     */
    @Select("""
            <script>
            SELECT id, plugin_id, install_source, version, sha256, manifest, package_kind, data_owner, database_identity,
                   table_prefix, attachment_owner_id, data_state, deleted
            FROM installed_plugin
            WHERE data_owner = #{pluginId} AND plugin_id = #{pluginId}
              AND deleted != 0 AND data_state IN ('retained', 'purging')
            <if test="lock">FOR UPDATE</if>
            </script>
            """)
    InstalledPlugin getUninstalledDataOwner(@Param("pluginId") String pluginId, @Param("lock") boolean lock);

    /**
     * 检查官方历史标识、在用版本和卸载保留的业务数据，防止跨来源接管。
     *
     * @param pluginId 插件标识
     * @param source 本次安装来源
     * @return 是否存在不兼容的来源
     */
    // 普通条件构造器会自动排除逻辑删除行，无法覆盖已卸载的官方标识和保留数据。
    @Select("""
            SELECT EXISTS(SELECT 1 FROM installed_plugin
             WHERE plugin_id = #{pluginId} AND install_source != #{source}
               AND (deleted = 0 OR data_state IS NOT NULL OR install_source = 'market'))
            """)
    boolean hasSourceConflict(@Param("pluginId") String pluginId, @Param("source") String source);

    /**
     * 查找卸载已提交但清理未完成的插件，供重启后继续处理逻辑删除记录。
     *
     * @return 待清理插件标识
     */
    @Select("SELECT data_owner FROM installed_plugin WHERE data_state = 'purging' AND deleted != 0")
    List<String> getPendingDeletionPluginIds();

    /**
     * 接回或清理完成后释放已逻辑删除的归属标记，防止旧记录被再次接管。
     *
     * @param id 原安装记录主键
     * @param state 本次处理前的数据状态
     * @return 实际释放的记录数
     */
    @Update("""
            UPDATE installed_plugin SET data_state = NULL
            WHERE id = #{id} AND deleted != 0 AND data_state = #{state}
            """)
    int clearUninstalledDataState(@Param("id") Long id, @Param("state") String state);
}
