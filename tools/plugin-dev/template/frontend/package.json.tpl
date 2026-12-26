{
  "name": "__ARTIFACT__-frontend",
  "version": "0.1.0",
  "private": true,
  "type": "module",
  "engines": {
    "node": "^26.0.0"
  },
  "scripts": {
    "whim:dev": "node ../../../whim dev __DIRECTORY__",
    "whim:debug": "node ../../../whim dev __DIRECTORY__ --debug-own-code",
    "whim:build": "node ../../../whim build __DIRECTORY__",
    "type-check": "vue-tsc --noEmit",
    "build": "npm run type-check && vite build"
  },
  "dependencies": {
    "@whim/plugin-sdk": "file:../../../whim-vue/packages/plugin-sdk",
    "naive-ui": "2.45.3",
    "pinia": "4.0.3",
    "vue": "3.5.43",
    "vue-router": "5.3.1"
  },
  "devDependencies": {
    "@types/node": "26.6.3",
    "@vitejs/plugin-vue": "6.0.9",
    "typescript": "npm:@typescript/typescript6@6.0.2",
    "vite": "8.3.1",
    "vue-tsc": "3.3.11"
  }
}
