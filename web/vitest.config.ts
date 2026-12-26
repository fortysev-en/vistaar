import { defineConfig } from 'vitest/config'

// Tests run as the free build; build.mjs replaces this same global for real builds (see --plus).
export default defineConfig({ define: { __IS_PLUS__: 'false' } })
