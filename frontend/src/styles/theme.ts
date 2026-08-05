export const breakpoints = {
  tablet: '768px',
  desktop: '1280px',
} as const;

export const theme = {
  breakpoints,
  colors: {
    // 배경/표면 (크림·톤)
    background: '#EEE2CC',
    backwhite: '#FFFFFF',
    surface: '#FFF7EA',
    surfaceMuted: '#F0E2C6',
    border: '#E7D6B8',
    borderMuted: '#F4EBD8',
    borderStrong: '#B49A72',

    // 텍스트
    text: '#4A3F32',
    textMuted: '#8A7B68',
    textSubtle: '#A9997F',
    textDisabled: '#D9CBB4',

    // Primary (오렌지) - 주요 액션
    primary: '#FF7A2F',
    primaryHover: '#F4611E',
    primaryPressed: '#D4520F',
    primaryLight: '#FFE1A6',

    // Secondary (그린) - 보조 액션/완료 상태
    secondary: '#8FC63D',
    secondaryHover: '#6A9C26',
    secondaryPressed: '#5E8A1F',
    secondaryLight: '#F4FBE9',

    // Accent (옐로우) - 강조/뱃지
    accent: '#FFC531',
    accentHover: '#B3820F',
    accentLight: '#FFF3E1',

    // Danger (레드) - 오류/경고
    danger: '#E0674A',
    dangerHover: '#B84A30',
    dangerLight: '#FDEEE6',

    white: '#ffffff',
  },
  fonts: {
    // 학교안심 둥근미소 (bold) - 제목/강조용
    heading: "'SchoolSafetyRoundedSmile', sans-serif",
    // 런드리고딕 (regular) - 본문용
    body: "'LaundryGothic', sans-serif",
  },
  fontWeights: {
    regular: 400,
    bold: 700,
  },
  fontSizes: {
    xs: '12px',
    sm: '14px',
    md: '16px',
    lg: '18px',
    xl: '20px',
    '2xl': '24px',
    '3xl': '28px',
    '4xl': '32px',
    '5xl': '40px',
  },
  spacing: {
    '2xs': '4px',
    xs: '6px',
    sm: '8px',
    md: '12px',
    lg: '16px',
    xl: '20px',
    '2xl': '24px',
    '3xl': '32px',
    '4xl': '40px',
    '5xl': '48px',
  },
  radii: {
    sm: '8px',
    md: '12px',
    lg: '16px',
    xl: '20px',
    '2xl': '24px',
    full: '999px',
  },
  lineHeights: {
    tight: 1.2, // 제목용
    base: 1.5, // 본문용
    loose: 1.8, // 긴 설명 텍스트용
  },
  // 프로토타입 box-shadow 관찰값(브라운 톤) 기준 4단계
  shadows: {
    sm: '0 1px 4px rgba(120, 80, 20, 0.12)', // 카드/칩
    md: '0 3px 8px rgba(120, 80, 20, 0.18)', // 드롭다운/툴팁
    lg: '0 16px 40px -14px rgba(120, 80, 20, 0.45)', // 팝오버/큰 카드
    xl: '0 24px 60px -18px rgba(120, 80, 20, 0.6)', // 모달
  },
  // 프로토타입 관찰값 0.12~0.15s 기준 (slow는 모달 등을 위한 관례값)
  transitions: {
    fast: '0.12s ease',
    base: '0.2s ease',
    slow: '0.3s ease',
  },
  // 프로토타입의 임의 큰 값(9999 등)을 정리된 스케일로 대체
  zIndex: {
    dropdown: 100,
    sticky: 200,
    overlay: 300,
    modal: 400,
    toast: 500,
    tooltip: 600,
  },
  layout: {
    maxWidth: '1120px', // 프로토타입 앱 프레임 너비
  },
  opacity: {
    disabled: 0.5,
    overlay: 0.6,
  },
} as const;

export type AppTheme = typeof theme;
