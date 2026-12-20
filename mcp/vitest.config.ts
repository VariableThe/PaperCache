import { defineConfig } from 'vitest/config'

export default defineConfig({
  test: {
    environment: 'node',
    // Keep these out of the desktop's root jsdom test run.
    include: ['test/**/*.fixtures.ts'],
    testTimeout: 15_000,
  },
})
