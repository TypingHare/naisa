"use client"

import { createTheme, ThemeProvider } from "@mui/material/styles"
import CssBaseline from "@mui/material/CssBaseline"

const ease = "cubic-bezier(0.22, 1, 0.36, 1)"
const theme = createTheme({
  spacing: 4,
  palette: {
    primary: { main: "#236344", dark: "#194a33", light: "#e8f2eb", contrastText: "#fff" },
    background: { default: "#f5f5f1", paper: "#fff" },
    text: { primary: "#202820", secondary: "#505c53" },
    divider: "#dce1da",
    error: { main: "#a53a32" },
  },
  shape: { borderRadius: 8 },
  typography: {
    fontFamily: '"DM Sans Variable", system-ui, sans-serif',
    fontSize: 14,
    h1: {
      fontSize: "clamp(2rem, 5vw, 2.75rem)",
      fontWeight: 500,
      lineHeight: 1.1,
      letterSpacing: "-0.035em",
    },
    h2: { fontSize: "1.25rem", fontWeight: 600, lineHeight: 1.3, letterSpacing: "-0.015em" },
    h3: { fontSize: "1rem", fontWeight: 600 },
    body2: { fontSize: "0.875rem" },
    caption: { fontSize: "0.8125rem", letterSpacing: 0 },
    button: { textTransform: "none", fontWeight: 600, letterSpacing: 0 },
  },
  transitions: {
    easing: { easeInOut: ease, easeIn: ease, easeOut: ease, sharp: ease },
    duration: {
      shortest: 120,
      shorter: 140,
      short: 160,
      standard: 180,
      complex: 220,
      enteringScreen: 200,
      leavingScreen: 160,
    },
  },
  components: {
    MuiButton: {
      defaultProps: { disableElevation: true, disableRipple: true },
      styleOverrides: { root: { minHeight: 36, paddingInline: 12, lineHeight: 1.4 } },
    },
    MuiPaper: { defaultProps: { elevation: 0 } },
    MuiTextField: { defaultProps: { size: "small", fullWidth: true } },
    MuiIconButton: { defaultProps: { disableRipple: true } },
    MuiTableCell: {
      styleOverrides: {
        root: { borderColor: "#e6e9e4", padding: "12px 16px" },
        head: { color: "#505c53", fontWeight: 600, backgroundColor: "#f7f8f5", whiteSpace: "nowrap" },
      },
    },
    MuiDialog: { styleOverrides: { paper: { borderRadius: 16 } } },
  },
})

export function Theme({ children }: { children: React.ReactNode }) {
  return (
    <ThemeProvider theme={theme}>
      <CssBaseline />
      {children}
    </ThemeProvider>
  )
}
