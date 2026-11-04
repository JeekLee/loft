# Tech Debt

알고도 미뤄 둔 것. 코드만 봐서는 안 보이는 함정은 `docs/KNOWN_ISSUES.md` 에 적는다.

## 형식

항목마다 ID 를 붙이고, 갚아도 지우지 않고 상태만 바꾼다(ID 재사용 금지).

```markdown
### TD-NNN: <한 줄 제목>

- 상태: Open | Paid (YYYY-MM-DD, PR #N)
- 영역: backend | realtime | frontend | infra | art
- 위치: `path/to/file`, …
- 내용: 무엇을 미뤘는가
- 이유: 왜 지금 하지 않는가
- 갚는 시점: 어떤 조건이 오면 갚는가
```

## 항목

### TD-001: eslint-plugin-boundaries 를 v5 에 고정

- 상태: Open
- 영역: frontend
- 위치: `apps/web/package.json`, `apps/web/eslint.config.js`, `apps/web/test/lint-boundaries.test.ts`
- 내용: 최신 메이저는 v7 이다. v6 에서 `boundaries/element-types` 가 `boundaries/dependencies` 로 바뀌었고, v7 은 `boundaries/entry-point` 등도 `dependencies` 정책으로 합치며 deprecated 경고를 낸다. 지금은 v5(5.4.0)로 고정해 옛 규칙 이름을 쓴다.
- 이유: 설계 문서와 M0 계획(Task 9)이 규칙 ID `element-types`·`entry-point` 를 그대로 요구하고, v5 에서는 경고 없이 동작한다.
- 갚는 시점: v5 가 ESLint 새 메이저를 지원하지 않게 되거나 보안 수정이 v7 에만 나올 때. 두 규칙을 `boundaries/dependencies` 정책 하나로 옮기고, 테스트의 규칙 ID 와 `{{ from.captured.slice }}` 템플릿 동작을 다시 확인한다.
