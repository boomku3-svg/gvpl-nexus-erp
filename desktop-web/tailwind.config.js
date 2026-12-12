/** @type {import('tailwindcss').Config} */
export default {
  darkMode: 'class',
  content: ['./index.html', './src/**/*.{ts,tsx}'],
  theme: {
    extend: {
      fontFamily: {
        sans: ['Inter', 'system-ui', '-apple-system', 'Segoe UI', 'Roboto', 'sans-serif'],
        mono: ['JetBrains Mono', 'ui-monospace', 'SFMono-Regular', 'Menlo', 'monospace'],
      },
      colors: {
        gvpl: {
          blue: '#0052CC',
          paper: '#F4F6F9',
          dark: '#0B1120',
          darkCard: '#131C31',
          darkHeader: '#1A2540',
        },
      },
    },
  },
  plugins: [],
};
