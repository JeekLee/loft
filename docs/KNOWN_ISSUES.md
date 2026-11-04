# Known Issues

코드만 봐서는 안 보이는 함정과 그 근거 파일을 적는다. 고쳐야 할 빚은 `docs/TECH_DEBT.md` 에 적는다.

## 형식

항목마다 ID 를 붙이고, 해결돼도 지우지 않고 상태만 바꾼다(ID 재사용 금지).

```markdown
### KI-NNN: <한 줄 제목>

- 상태: Open | Resolved (YYYY-MM-DD, PR #N)
- 영역: backend | realtime | frontend | infra | art
- 근거 파일: `path/to/File.java:줄`, …
- 증상: 무엇이 어떻게 잘못 보이거나 동작하는가
- 원인: 왜 그런가
- 피하는 법: 이 코드를 만질 때 지켜야 할 것
```

## 항목

### KI-001: 대문자 이름 변수에 담은 JSX 문자열은 i18n 린트를 통과한다

- 상태: Open
- 영역: frontend
- 근거 파일: `apps/web/eslint.config.js` (`i18next/no-literal-string`), `apps/web/test/lint-boundaries.test.ts`
- 증상: `const BANNER = <p>안녕</p>` 이나 `const H = () => <p>안녕</p>` 는 오류가 나지 않는다. `const Hello = …` 는 오류가 난다.
- 원인: `eslint-plugin-i18next` 는 이름이 전부 대문자(`/^[A-Z_-]+$/`)인 변수 선언 안의 문자열을 상수로 보고 건너뛴다.
- 피하는 법: 컴포넌트는 PascalCase 로 짓고, 화면 문자열을 대문자 상수에 담지 않는다. 린트 테스트에서 컴포넌트 이름을 한 글자 대문자로 쓰지 않는다.
