# Ember

홈서버(rock5t)의 CPU 온도, 부하, 서비스 상태를 휴대폰 홈 화면 위젯으로 보는 프로젝트. 자세한 내용은 [SPEC.md](SPEC.md).

```
agent/     ember-agent (Go, 표준 라이브러리만 사용)
android/   안드로이드 앱 + Glance 위젯 (Kotlin, Compose)
deploy/    rock5t용 docker-compose
```

## ember-agent

```sh
cd agent
go test ./...
EMBER_TOKEN=dev EMBER_HOST=rock5t go run ./cmd/ember-agent   # Linux에서 실행
curl -H "Authorization: Bearer dev" localhost:8787/v1/status
```

| 환경 변수 | 기본값 | 설명 |
|---|---|---|
| `EMBER_TOKEN` | (필수) | Bearer 토큰 |
| `EMBER_HOST` | 호스트 이름 | 응답의 `host` |
| `EMBER_ADDR` | `:8787` | 수신 주소 |
| `EMBER_RESTARTABLE` | | 다시 시작을 허용할 서비스 (쉼표 구분) |
| `EMBER_THERMAL_DIR` | `/sys/class/thermal` | 이미지 안에서는 `/host/thermal` |
| `EMBER_THERMAL_ZONE` | 자동 | 쓸 thermal zone의 `type` |
| `EMBER_PROC_DIR` | `/proc` | |
| `EMBER_DOCKER_SOCKET` | `/var/run/docker.sock` | |

구현됨: `GET /healthz`, `GET /v1/status` (인증, 5초 캐시). 나머지 엔드포인트는 501을 돌려준다.

### 배포 (rock5t)

```sh
cd deploy
cp .env.example .env   # EMBER_TOKEN, EMBER_BIND 채우기
docker compose up -d --build
```

위젯에 보일 컨테이너에는 `ember.show=true` 라벨(선택: `ember.name`)을 붙인다.

## Android

Android Studio로 `android/` 폴더를 연다. 명령줄에서는:

```sh
cd android
./gradlew assembleDebug testDebugUnitTest
```

앱에서 서버를 여러 대 등록할 수 있다 (서버마다 이름, `https://` 주소, 토큰, 경고 온도).
위젯을 홈 화면에 놓을 때 보여 줄 서버를 고르고, 길게 눌러 다시 고를 수 있다. 모든 서버가 15분마다(설정에서 변경) 갱신된다.
