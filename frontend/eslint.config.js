import js from '@eslint/js'
import globals from 'globals'
import tseslint from 'typescript-eslint'
import pluginVue from 'eslint-plugin-vue'
import prettier from 'eslint-config-prettier'

export default tseslint.config(
  // Base JS recommended rules
  js.configs.recommended,

  // TypeScript recommended rules
  ...tseslint.configs.recommended,

  // Vue 3 recommended rules
  ...pluginVue.configs['flat/recommended'],

  // Prettier disables formatting rules that conflict with prettier
  prettier,

  {
    files: ['**/*.{ts,tsx,vue}'],
    languageOptions: {
      globals: globals.browser,
      parserOptions: {
        parser: tseslint.parser,
        extraFileExtensions: ['.vue'],
      },
    },
    rules: {
      // ─── TypeScript ───────────────────────────────────────────
      '@typescript-eslint/no-explicit-any': 'warn',         // Discourage any
      '@typescript-eslint/no-unused-vars': ['error', {
        argsIgnorePattern: '^_',
        varsIgnorePattern: '^_',
      }],
      '@typescript-eslint/consistent-type-imports': ['error', {
        prefer: 'type-imports',
      }],

      // ─── Vue 3 ────────────────────────────────────────────────
      'vue/component-name-in-template-casing': ['error', 'PascalCase'],
      'vue/multi-word-component-names': 'error',            // No single-word components
      'vue/no-v-html': 'warn',                              // XSS risk
      'vue/require-default-prop': 'error',
      'vue/require-prop-types': 'error',
      'vue/no-unused-vars': 'error',
      'vue/padding-line-between-blocks': 'error',           // Blank lines between script/template/style

      // ─── General ──────────────────────────────────────────────
      'no-console': ['warn', { allow: ['warn', 'error'] }], // Use proper logging
      'prefer-const': 'error',
      'no-var': 'error',
      'eqeqeq': ['error', 'always'],                        // === not ==
    },
  },

  {
    // Relax some rules for config files
    files: ['vite.config.ts', 'eslint.config.js'],
    rules: {
      'vue/multi-word-component-names': 'off',
    },
  },

  {
    ignores: ['dist/**', 'node_modules/**', '*.min.js'],
  },
)
