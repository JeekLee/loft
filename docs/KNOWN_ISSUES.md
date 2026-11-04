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

(아직 없음)
