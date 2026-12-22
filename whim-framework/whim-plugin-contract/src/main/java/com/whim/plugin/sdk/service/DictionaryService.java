package com.whim.plugin.sdk.service;

import com.whim.plugin.sdk.HostOperation;

import java.util.Map;

/**
 * @author Jince
 * @date 2026/12/22
 * @description 读取当前登录用户可见的系统字典选项。
 */
public interface DictionaryService {
    /**
     * 以字典值为键，按系统排序返回标签。
     *
     * @param type 字典类型编码
     * @return 字典值与标签的有序映射
     */
    @HostOperation("dictionary.read")
    Map<String, String> getDictionaryOptions(String type);
}
