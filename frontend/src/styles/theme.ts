export const theme = {
  colors: {
    background: '#ffffff',
    text: '#08060d',
    textMuted: '#6b6375',
    primary: '#aa3bff',
    border: '#e5e4e7',
  },
  fontSizes: {
    sm: '14px',
    md: '16px',
    lg: '24px',
    xl: '40px',
  },
} as const;

export type AppTheme = typeof theme;
