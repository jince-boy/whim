package example.whim.organization;

import com.whim.plugin.sdk.PluginOperationRegistry;
import com.whim.plugin.sdk.WhimPlugin;
import com.whim.plugin.sdk.service.OrganizationService;
import example.whim.organization.service.NoteService;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Import;
import example.whim.organization.model.dto.NoteAddDTO;
import example.whim.organization.model.dto.NoteDeleteDTO;
import example.whim.organization.model.dto.NoteQueryDTO;
import example.whim.organization.model.dto.NoteUpdateDTO;

/**
 * @author Jince
 * @date 2026/12/16
 * @description 使用 Whim 组织服务的独立插件示例。
 */
@Import(NoteService.class)
@RequiredArgsConstructor
public final class OrganizationDirectoryPlugin implements WhimPlugin {

    private final OrganizationService organizationService;
    private final NoteService notes;

    /**
     * 注册组织目录页面使用的查询操作。
     *
     * @param registry 插件操作注册器
     */
    @Override
    public void start(PluginOperationRegistry registry) {
        registry.registerQuery("page", Void.class, (context, input) -> organizationService.getDepartments(null, null));
        registry.registerQuery("getNotes", NoteQueryDTO.class, (context, query) -> notes.getNotes(query));
        registry.registerQuery("addNote", NoteAddDTO.class, (context, note) -> notes.addNote(note));
        registry.registerCommand("updateNote", NoteUpdateDTO.class, (context, note) -> notes.updateNote(note));
        registry.registerCommand("deleteNote", NoteDeleteDTO.class, (context, note) -> notes.deleteNote(note));
    }
}
