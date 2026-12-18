import { defineConfig } from 'vitest/config'

export default defineConfig({
  test: {
    include: ['tests/unit/**/*.test.tsx', 'tests/unit/**/*.test.ts'],
    environment: 'jsdom',
    pool: 'threads',
    maxWorkers: 1,
  },
  oxc: { jsx: { runtime: 'automatic' } },
})
