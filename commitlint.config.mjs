export default {
  extends: ['@commitlint/config-conventional'],
  rules: {
    'scope-enum': [
      1,
      'always',
      [
        'skins',
        'cards',
        'i18n',
        'voice',
        'overlay',
        'sdk',
        'tools',
        'tests',
        'ci',
        'docs',
        'deps',
        'release'
      ]
    ],
    'subject-case': [2, 'never', ['start-case', 'pascal-case', 'upper-case']],
    'header-max-length': [2, 'always', 100]
  }
};
