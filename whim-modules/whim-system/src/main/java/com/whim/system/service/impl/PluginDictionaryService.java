package com.whim.system.service.impl;

import com.whim.core.auth.AuthenticationContext;
import com.whim.core.exception.UnauthenticatedException;
import com.whim.plugin.sdk.service.DictionaryService;
import com.whim.system.model.vo.dict.SysDictDataVO;
import com.whim.system.service.ISysDictDataService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * @author Jince
 * @date 2026/12/22
 * @description 复用系统登录用户的字典选项查询，仅公开字典值和标签。
 */
@Service
@RequiredArgsConstructor
public class PluginDictionaryService implements DictionaryService {
    private final AuthenticationContext authentication;
    private final ISysDictDataService dictionaries;

    /**
     * 按系统字典顺序查询选项，不向插件暴露管理字段及备注。
     *
     * @param type 字典类型编码
     * @return 字典值和标签的映射
     */
    @Override
    public Map<String, String> getDictionaryOptions(String type) {
        if (!authentication.isLogin()) {
            throw new UnauthenticatedException("访问系统字典需要登录");
        }
        if (type == null || type.isBlank() || type.length() > 100) {
            throw new IllegalArgumentException("字典类型编码无效");
        }
        Map<String, String> options = new LinkedHashMap<>();
        for (SysDictDataVO entry : dictionaries.getDictDataByType(type)) {
            options.put(entry.getValue(), entry.getLabel());
        }
        return options;
    }
}
