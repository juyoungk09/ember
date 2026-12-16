````markdown
# Ember 개발 명세서

> 상태: 초안 (2026-12-16). 포트폴리오 첫 화면의 위젯 데모(`src/components/HomeScreen.astro`)를 기준으로 썼습니다.
> **[결정 필요]** 표시는 아직 정하지 않은 부분입니다.
> Ember 저장소를 따로 만들면 이 파일을 그쪽으로 옮기세요.

## 1. 개요

| 항목 | 내용 |
|---|---|
| 한 줄 소개 | 홈서버의 CPU 온도, 부하, 서비스 상태를 휴대폰 홈 화면에서 보는 안드로이드 위젯과 API 서버 |
| 대상 서버 | Rock 5T (RK3588, ARM64, Linux), 호스트 이름 `rock5t` |
| 사용자 | 나 혼자 (서버 관리자 1명). 앱에 서버를 여러 대 등록할 수 있다 |
| 구성 | 안드로이드 앱 + 홈 화면 위젯 (Kotlin, Jetpack Glance), API 서버 (Go), Docker 배포 |

### 목표
- SSH에 들어가지 않고 휴대폰 홈 화면만 보고 서버 상태를 안다.
- 서비스가 멈추면 위젯에서 바로 눈에 띄고, 앱에서 다시 시작할 수 있다.

### 하지 않는 것 (1차 범위 밖)
- 여러 사용자 계정
- 장기 지표 저장, 대시보드 (Grafana 등이 할 일)
- 푸시 알림 (2차 후보, 9장 참고)

## 2. 전체 구조

```
┌──────────── 휴대폰 ────────────┐          ┌──────── 홈서버 rock5t ────────┐
│ Glance 위젯 ─┐                  │          │                              │
│              ├─ Repository ─────┼─ HTTPS ─▶│ ember-agent (Go, Docker)      │
│ 앱 화면 ─────┘   │              │ 사설망   │  ├─ /sys/class/thermal        │
│                  └ DataStore    │          │  ├─ /proc/stat, /proc/loadavg │
│ WorkManager (15분 주기)         │          │  └─ Docker Engine API (소켓)  │
└─────────────────────────────────┘          └──────────────────────────────┘
```

- 위젯과 앱은 같은 Repository를 쓰고, 마지막 응답을 DataStore에 저장한다.
- 위젯은 화면을 그릴 때 네트워크를 쓰지 않고 저장된 값만 읽는다. 네트워크 요청은 WorkManager 작업과 새로고침 버튼에서만 한다.

### 연결 방식 **[결정 필요]**
| 안 | 장점 | 단점 |
|---|---|---|
| **A. Tailscale (추천)** | 포트를 열지 않음, 설정 간단, 휴대폰 앱 있음 | 휴대폰에서 Tailscale이 켜져 있어야 함 |
| B. Cloudflare Tunnel + Access | 어디서나 접속, 도메인 주소 | Access 토큰 처리가 위젯에서 번거로움 |
| C. 공유기 포트 포워딩 | 추가 도구 없음 | 서버가 인터넷에 직접 노출됨. 쓰지 않는다 |

## 3. 위젯 명세

### 3.1 크기와 배치
Glance `SizeMode.Responsive`로 두 크기를 지원한다.

| 크기 | 최소 크기(dp) | 보이는 것 |
|---|---|---|
| 2×2 | 110 × 110 | 호스트 이름, 새로고침, CPU 온도, 부하 막대, 갱신 시각 |
| 4×2 | 250 × 110 | 2×2 내용 + 오른쪽에 서비스 목록 (최대 4개) |

4×2 배치 (데모와 같음):
```
┌───────────────────────┬──────────────────┐
│ rock5t            ⟳   │ portfolio 실행 중 │
│ 62°                   │ booking   실행 중 │
│ CPU 온도              │ agent     실행 중 │
│ 부하 ▓▓▓░░░░░░  34%   │ bot     ■ 멈춤    │
│ 12:00 갱신            │                  │
└───────────────────────┴──────────────────┘
```

### 3.2 상태 표시 규칙
| 상황 | 표시 |
|---|---|
| CPU 온도 < 80° | 기본 색, 라벨 "CPU 온도" |
| CPU 온도 ≥ 80° | 온도, 라벨, 부하 막대를 경고 색(주황)으로. 라벨 "쓰로틀링 중" |
| 서비스 running | 초록 "실행 중" |
| 서비스 exited / dead | 빨강 "■ 멈춤" |
| 서비스 restarting | 주황 "재시작 중" |
| 서비스 unhealthy | 주황 "응답 없음" |
| 서비스가 5개 이상 | 멈춘 것 먼저, 그다음 이름순으로 4개. 넘치면 "+N" |
| 마지막 갱신이 30분 이상 지남 | 갱신 시각을 "35분 전"으로 바꾸고 흐리게 |
| 서버에 닿지 않음 | 값은 그대로 두고 갱신 시각 옆에 "연결 안 됨" |
| 처음 설치, 값 없음 | "서버 주소를 설정해 주세요" + 누르면 설정 화면 |

경고 기준 온도(기본 80°)는 서버마다 서버 편집 화면에서 바꿀 수 있게 한다.

### 3.3 터치 영역
| 영역 | 동작 |
|---|---|
| 새로고침 버튼 | 즉시 갱신 (`ActionCallback` → 일회성 WorkManager 작업). 도는 동안 아이콘 대신 진행 표시 |
| 온도 영역 | 앱의 온도 기록 화면 열기 |
| 부하 영역 | 앱의 부하 그래프 화면 열기 |
| 서비스 한 줄 | 앱의 그 서비스 상세 화면 열기 |
| 그 밖의 빈 곳 | 앱 첫 화면 열기 |

화면 이동은 딥링크(`ember://temp`, `ember://load`, `ember://service/{name}`)로 한다.

### 3.4 갱신
- 주기: WorkManager `PeriodicWorkRequest` 15분 (안드로이드 최소값). 네트워크 연결 조건을 건다.
- 수동: 새로고침 버튼. 연속으로 눌러도 진행 중이면 무시한다.
- 실패하면 지수 백오프로 다시 시도하고, 화면에는 마지막 성공 값을 유지한다.
- 타임아웃 5초.

## 4. 앱 화면

### 4.1 여러 서버
- 앱에 서버를 여러 대 등록한다. 서버마다 이름, 주소, 토큰, 경고 온도를 따로 둔다. 토큰은 서버별로 암호화해 저장한다.
- 갱신 주기는 앱 전체에 하나. 주기 작업은 등록된 모든 서버를 동시에 갱신한다.
- 위젯은 하나에 서버 하나. 위젯을 놓을 때 서버를 고르고, 길게 눌러 다시 고를 수 있다. 고른 서버가 지워지면 첫 번째 서버를 보여 준다.
- 딥링크에 서버 id가 들어간다: `ember://server/{id}`, `ember://server/{id}/temp`, `.../load`, `.../service/{name}`, 서버 추가 `ember://servers/new`.
- ember-agent는 바뀌지 않는다. 서버마다 ember-agent를 하나씩 띄운다.

### 4.2 화면 목록

| 화면 | 내용 |
|---|---|
| 서버 목록 (첫 화면) | 서버마다 위젯 왼쪽 칸과 같은 요약 카드 + 서비스 개수/멈춤 수. 모두 새로고침 |
| 서버 상세 | 위젯과 같은 요약 + load average + 전체 서비스 목록 |
| 서버 추가/편집 | 이름, 주소, 토큰, 경고 온도. 편집에서는 삭제 |
| 온도 기록 | 최근 1시간 온도 그래프 (서버가 1분 간격으로 보관한 값) |
| 부하 그래프 | 최근 1시간 CPU 사용률, 1·5·15분 load average |
| 서비스 상세 | 상태, 이미지, 실행 시간, 재시작 횟수. 멈춘 서비스는 **다시 시작** 버튼 |
| 설정 | 갱신 주기 (15/30/60분) |

- 다시 시작 버튼은 확인 대화상자를 거친다. 위젯에서는 바로 다시 시작하지 않는다.
- UI는 Jetpack Compose + Material 3. 다크 모드 지원.

## 5. API 서버 (ember-agent)

### 5.1 공통
- 언어: Go. 외부 의존성은 최소화한다 (표준 `net/http`, Docker는 Unix 소켓에 직접 HTTP 요청).
- 인증: `Authorization: Bearer <token>`. 토큰은 환경 변수 `EMBER_TOKEN`. 맞지 않으면 401.
- 응답: JSON, 시각은 RFC 3339 (UTC).
- 읽기 요청은 서버 쪽에서 5초 캐시한다 (여러 번 눌러도 서버에 부담이 없게).

### 5.2 엔드포인트

**`GET /v1/status`** — 위젯이 쓰는 요약 (한 번의 요청으로 위젯 전체를 그린다)
```json
{
  "host": "rock5t",
  "time": "2026-12-16T03:00:00Z",
  "cpu": { "tempC": 62.4, "usage": 0.34, "load": [0.82, 0.71, 0.65] },
  "services": [
    { "name": "portfolio", "state": "running", "health": "healthy" },
    { "name": "bot", "state": "exited", "exitCode": 1 }
  ]
}
```

**`GET /v1/history?metric=temp|usage&minutes=60`** — 그래프용, 1분 간격 값 (메모리에 최근 24시간만 보관)
```json
{ "metric": "temp", "step": 60, "points": [[1765854000, 61.9], [1765854060, 62.4]] }
```

**`GET /v1/services/{name}`** — 서비스 상세. `ember.show` 라벨이 없는 컨테이너는 404. Docker에 닿지 않으면 503.
```json
{ "name": "bot", "state": "exited", "exitCode": 1, "image": "bot:latest",
  "startedAt": "2026-12-16T01:00:00Z", "finishedAt": "2026-12-16T02:00:00Z",
  "restartCount": 4, "restartable": true }
```

**`POST /v1/services/{name}/restart`** — 다시 시작
- 허용 목록(`EMBER_RESTARTABLE=portfolio,booking,agent,bot`)에 있는 컨테이너만 가능. 아니면 403.
- 서비스마다 1분에 한 번으로 제한. 넘으면 429 + `Retry-After`. 실패한 시도도 횟수에 넣는다.
- docker-socket-proxy가 막으면(`POST=0`) 403과 원인 메시지.
- 성공하면 `/v1/status` 캐시를 비워 다음 요청에 바로 반영한다.

**`GET /healthz`** — 인증 없이 200 (컨테이너 헬스체크용)

### 5.3 값 읽는 방법
| 값 | 출처 |
|---|---|
| CPU 온도 | `/sys/class/thermal/thermal_zone*/temp` 중 `type`이 CPU인 영역 (Rock 5T에서 실제 이름 확인 필요) |
| CPU 사용률 | `/proc/stat`을 1초 간격으로 두 번 읽어 계산 (백그라운드에서 계속 갱신) |
| load average | `/proc/loadavg` |
| 서비스 | Docker Engine API `GET /containers/json?all=true`, 상세는 `GET /containers/{id}/json` (docker-socket-proxy 경유) |
| 기록 | 위 온도·사용률을 1분마다 메모리에 저장 (최근 24시간, 재시작하면 비워짐) |

어떤 컨테이너를 보여 줄지는 라벨 `ember.show=true`가 붙은 것만으로 한다. 표시 이름은 `ember.name` 라벨, 없으면 컨테이너 이름.

### 5.4 배포
전체 파일은 `deploy/docker-compose.yml`, 순서는 `docs/INSTALL.md`.

- `ember-agent` + `docker-socket-proxy`(tecnativa, v0.5.0) 두 컨테이너. 에이전트는 `EMBER_DOCKER_SOCKET=tcp://docker-proxy:2375`로 프록시만 쓰고 Docker 소켓을 직접 받지 않는다.
- 프록시는 기본 `CONTAINERS=1, POST=0` (조회만). 다시 시작은 꺼져 있다.
- 포트는 `127.0.0.1:8787`에만 열고, 휴대폰에서는 `tailscale serve`가 만든 HTTPS 주소로 들어온다.
- 이미지는 `linux/arm64` 멀티 스테이지 빌드, 최종 이미지는 `distroless/static:nonroot` (root 아님). 헬스체크는 `ember-agent -healthcheck`.

**다시 시작과 보안 (확인한 사실).** `docker.sock`을 `:ro`로 마운트해도 Docker API 호출은 막히지 않는다.
docker-socket-proxy에는 "다시 시작만" 여는 설정이 없다: `ALLOW_RESTARTS=1`만으로는 403이고, `POST=1`을 켜면
컨테이너 생성·exec·삭제까지 열린다 (v0.5.0으로 직접 시험). 그래서 다시 시작은 `.env`의 `EMBER_DOCKER_POST=1` +
`EMBER_RESTARTABLE`로 사용자가 켜는 선택 기능으로 두고, 켜면 토큰이 관리자 권한에 가깝다는 점을 INSTALL.md에 적었다.

## 6. 안드로이드 구조

```
app/
  ui/            Compose 화면 (서버 목록·상세·편집, 온도/부하 그래프, 서비스 상세, 설정)
  widget/        EmberWidget (GlanceAppWidget), Receiver, RefreshAction, WidgetConfigActivity (서버 선택)
  data/          EmberApi (Retrofit), ServerStore, StatusCache, EmberRepository
  work/          RefreshWorker (CoroutineWorker), RefreshScheduler
```
- 최소 SDK 26 (Android 8).
- 토큰은 서버별로 `EncryptedSharedPreferences`에 저장.
- 그래프와 서비스 상세, 다시 시작은 화면에서 바로 요청하고 캐시하지 않는다.
- 갱신이 끝나면 `EmberWidget().updateAll(context)`로 모든 위젯을 다시 그린다.

## 7. 오류 처리

| 상황 | 서버 | 위젯 | 앱 |
|---|---|---|---|
| 토큰 틀림 | 401 | "설정 확인 필요" | 설정 화면으로 안내 |
| 서버 꺼짐/네트워크 없음 | - | 마지막 값 + "연결 안 됨" | 다시 시도 버튼 |
| 온도 파일 못 읽음 | `tempC: null` | "--°" | "온도 센서를 읽지 못했습니다" |
| Docker 소켓 없음 | `services: null` | 서비스 목록 자리에 "목록 없음" | 같은 문구 |
| 재시작 허용 안 됨 | 403 + 메시지 | - | 메시지 표시. 허용 목록에 없으면 버튼을 숨긴다 |
| 재시작 너무 잦음 | 429 + `Retry-After` | - | "1분에 한 번만" 메시지 |
| 재시작 실패 | 500 + 메시지 | - | 실패 메시지와 다시 시도 |
| 기록 없음 (에이전트 막 시작) | `points: []` | - | "아직 기록이 없습니다" |

## 8. 일정 (제안)

| 단계 | 내용 | 예상 | 상태 (2026-12-17) |
|---|---|---|---|
| 1 | ember-agent: `/v1/status`, 인증, Docker 배포 | 2일 | 완료 |
| 2 | 위젯 2×2/4×2 화면, 15분 갱신, 새로고침 | 3일 | 완료 (실기기 확인 전) |
| 3 | 앱 화면 (첫 화면, 설정, 서비스 상세) + 딥링크 | 3일 | 완료, 여러 서버 포함 |
| 4 | 그래프용 `/v1/history`, 온도·부하 화면 | 2일 | 완료 |
| 5 | 다시 시작 기능 | 1일 | 완료, 기본 꺼짐 (5.4) |
| 6 | 실제 화면 캡처 → 포트폴리오 상세 페이지 갱신 | 0.5일 | 남음 |

## 9. 나중에 할 것
- 80° 이상이 5분 넘게 이어지거나 서비스가 멈추면 푸시 알림 (서버가 FCM 또는 ntfy로 전송)
- 디스크 사용량, 메모리, 네트워크 사용량
- 잠금 화면/Wear OS 타일

## 10. 결정 목록
코드에는 아래 값으로 들어가 있다. 바꾸려면 알려 줄 것.

| 항목 | 지금 값 | 남은 일 |
|---|---|---|
| 1. 연결 방식 | Tailscale + `tailscale serve` (HTTPS) | - |
| 2. 다시 시작 / Docker 소켓 | docker-socket-proxy, 기본 조회만. 다시 시작은 사용자가 `.env`로 켬 (5.4) | 켤지 말지는 서버마다 사용자가 정한다 |
| 3. 최소 안드로이드 | 26 (Android 8) | - |
| 4. 경고 온도 기본값 | 80°, 서버마다 바꿀 수 있음 | Rock 5T 쓰로틀링 시작점 확인 |
| 5. HTTP 클라이언트 | Retrofit + kotlinx.serialization | - |
| 6. 온도 센서 zone | 이름에 cpu → soc → 첫 zone 순 자동 선택 | Rock 5T에서 실제 type 이름 확인 |

````