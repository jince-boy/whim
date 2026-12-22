import { lightTheme, type GlobalThemeOverrides } from 'naive-ui'
import tinycolor from 'tinycolor2'

// 默认主色直接取自 Naive UI，深色模式使用组件库对应的原生配色。
export const defaultPrimaryColor = lightTheme.common.primaryColor

// 使用同一套全局字体变量，避免原生元素和组件库的字体不一致。
export const fontThemeOverrides = {
  fontFamily: 'var(--app-font-family)',
  fontFamilyMono: 'var(--app-font-family-mono)',
}

export const pageCardThemeOverrides = {
  borderRadius: '8px',
} satisfies NonNullable<GlobalThemeOverrides['Card']>

export const pageTabThemeOverrides = {
  tabBorderRadius: '6px',
  tabTextColorActiveSegment: 'var(--primary-color)',
  tabTextColorHoverSegment: 'var(--primary-color)',
} satisfies NonNullable<GlobalThemeOverrides['Tabs']>

// 提取公共配置
const commonThemeOverrides: GlobalThemeOverrides = {
  common: {
    ...fontThemeOverrides,
    fontWeightStrong: '600',
  },
  Dialog: {
    contentMargin: '32px 0',
    iconSize: '22px',
  },
  Switch: {
    railHeightSmall: '20px',
    railWidthSmall: '36px',
    buttonHeightSmall: '16px',
    buttonWidthSmall: '16px',
    buttonWidthPressedSmall: '20px',
  },
  Card: {
    paddingSmall: '12px',
    paddingMedium: '12px',
    paddingLarge: '12px',
    paddingHuge: '12px',
  },
}

export const lightThemeOverrides: GlobalThemeOverrides = {
  ...commonThemeOverrides,
}

export const darkThemeOverrides: GlobalThemeOverrides = {
  ...commonThemeOverrides,
}

/** 宿主和插件使用相同的主题配色与按钮悬停、按下效果。 */
export function getThemeOverrides(dark: boolean, primaryColor: string): GlobalThemeOverrides {
  const defaults = dark ? darkThemeOverrides : lightThemeOverrides
  if (primaryColor === defaultPrimaryColor) return defaults
  const primary = tinycolor(primaryColor)
  const hover = primary.clone().lighten(5).toHexString()
  return {
    ...defaults,
    common: {
      ...defaults.common,
      primaryColor: primary.toHexString(),
      primaryColorHover: hover,
      primaryColorPressed: primary.clone().darken(10).toHexString(),
      primaryColorSuppl: hover,
    },
  }
}
