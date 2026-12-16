package example.whim.organization.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import example.whim.organization.mapper.NoteMapper;
import example.whim.organization.model.dto.NoteAddDTO;
import example.whim.organization.model.dto.NoteDeleteDTO;
import example.whim.organization.model.dto.NoteQueryDTO;
import example.whim.organization.model.dto.NoteUpdateDTO;
import example.whim.organization.model.entity.Note;

import java.util.Map;

/**
 * @author Jince
 * @date 2026/12/16
 * @description 个人备忘，由宿主强制绑定创建人及角色范围。
 */
public class NoteService extends ServiceImpl<NoteMapper, Note> {

    /**
     * 返回本人可见的备忘，主键转为字符串以保留大整数精度。
     *
     * @param query 标题及分页参数
     * @return 备忘分页
     */
    public Map<String, Object> getNotes(NoteQueryDTO query) {
        String title = query.getTitle();
        Page<Note> page = lambdaQuery().like(title != null && !title.isBlank(), Note::getTitle, title)
                .orderByDesc(Note::getId).page(new Page<>(query.getPageNum(), query.getPageSize()));
        return Map.of("currentPage", page.getCurrent(), "size", page.getSize(), "pages", page.getPages(),
                "total", page.getTotal(), "data", page.getRecords().stream().map(note -> Map.of(
                        "id", note.getId().toString(), "title", note.getTitle(),
                        "value", note.getContent(), "version", note.getVersion())).toList());
    }

    /**
     * 新增当前账号的备忘。
     *
     * @param draft 标题和内容
     * @return 新主键
     */
    public String addNote(NoteAddDTO draft) {
        Note note = new Note();
        note.setTitle(draft.getTitle().strip());
        note.setContent(draft.getValue());
        if (!save(note)) {
            throw new IllegalArgumentException("保存备忘失败");
        }
        return note.getId().toString();
    }

    /**
     * 限定原版本号更新备忘，避免覆盖其他标签页的修改。
     *
     * @param edit 要修改的备忘
     */
    public void updateNote(NoteUpdateDTO edit) {
        if (!lambdaUpdate().eq(Note::getId, edit.getId()).eq(Note::getVersion, edit.getVersion())
                .set(Note::getTitle, edit.getTitle().strip()).set(Note::getContent, edit.getValue())
                .set(Note::getVersion, Math.incrementExact(edit.getVersion())).update()) {
            throw new IllegalArgumentException("备忘已变化，请刷新后重试");
        }
    }

    /**
     * 按主键及版本号逻辑删除当前用户的备忘。
     *
     * @param target 目标主键与版本号
     */
    public void deleteNote(NoteDeleteDTO target) {
        if (!remove(Wrappers.<Note>lambdaQuery().eq(Note::getId, target.getId()).eq(Note::getVersion, target.getVersion()))) {
            throw new IllegalArgumentException("备忘已变化，请刷新后重试");
        }
    }
}
