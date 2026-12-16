# Ember 설치 가이드

서버에 `ember-agent`를 띄우고, 휴대폰에 앱을 설치해 위젯을 놓기까지의 순서입니다.
서버가 여러 대면 **2~4장을 서버마다** 반복하고, 앱에서 서버를 하나씩 추가하면 됩니다.

```
휴대폰 (Ember 앱 + 위젯) ──HTTPS(Tailscale)──▶ 서버: ember-agent ──▶ docker-socket-proxy ──▶ Docker
                                                         └──▶ /sys/class/thermal, /proc
```

## 1. 준비물

| 어디 | 필요한 것 |
|---|---|
| 서버 | Linux (arm64 또는 amd64), Docker Engine + Compose 플러그인 (`docker compose version`으로 확인) |
| 휴대폰 | Android 8.0 이상, [Tailscale 앱](https://tailscale.com/download) |
| PC (앱 빌드용) | Android Studio, 또는 JDK 17 + Android SDK |
| 공통 | 서버와 휴대폰이 같은 Tailscale 계정(tailnet)에 로그인 |

앱은 `https://` 주소만 받습니다. 아래 3장의 `tailscale serve`가 HTTPS 주소를 만들어 줍니다.

## 2. 서버에 ember-agent 띄우기

### 2.1 코드 받기와 설정

```sh
git clone <이 저장소 주소> ember
cd ember/deploy
cp .env.example .env
openssl rand -hex 32        # 나온 값을 .env의 EMBER_TOKEN에 넣는다
nano .env
```

`.env`에서 채울 값:

| 항목 | 설명 |
|---|---|
| `EMBER_TOKEN` | 앱에 넣을 토큰. **서버마다 다르게** 만든다 |
| `EMBER_HOST` | 응답에 들어갈 서버 이름 (예: `rock5t`) |
| `EMBER_BIND` | `127.0.0.1` 그대로 둔다 (밖에서는 Tailscale로만 접근) |
| `EMBER_THERMAL_ZONE` | 비워 둔다. 온도가 이상하면 2.3절 참고 |
| `EMBER_RESTARTABLE`, `EMBER_DOCKER_POST` | 다시 시작 기능. 기본은 꺼짐. 6장 참고 |

> **amd64 서버**라면 `docker-compose.yml`의 `platforms: [linux/arm64]`를 `[linux/amd64]`로 바꾼다.

### 2.2 실행

```sh
docker compose up -d --build
docker compose ps            # ember-agent가 (healthy)가 될 때까지 30초쯤 기다린다
```

동작 확인 (서버에서):

```sh
TOKEN=$(grep ^EMBER_TOKEN .env | cut -d= -f2)
curl -s -H "Authorization: Bearer $TOKEN" localhost:8787/v1/status
```

`{"host":"rock5t","time":...,"cpu":{"tempC":62.4,...},"services":[...]}` 같은 JSON이 나오면 됩니다.

### 2.3 온도가 `null`이거나 이상할 때

```sh
for z in /sys/class/thermal/thermal_zone*; do echo "$z $(cat $z/type) $(cat $z/temp)"; done
```

에이전트는 type 이름에 `cpu`가 들어간 zone, 없으면 `soc`가 들어간 zone, 그것도 없으면 첫 zone을 씁니다.
원하는 zone의 type 이름(예: `soc-thermal`)을 `.env`의 `EMBER_THERMAL_ZONE`에 넣고 `docker compose up -d`로 다시 띄웁니다.

### 2.4 위젯에 보일 컨테이너 고르기

라벨 `ember.show=true`가 붙은 컨테이너만 보입니다. 각 서비스의 compose 파일에 추가하세요.

```yaml
services:
  portfolio:
    # ...
    labels:
      ember.show: "true"
      ember.name: portfolio   # 선택. 없으면 컨테이너 이름
```

라벨은 실행 중인 컨테이너에 붙일 수 없으니, 그 서비스 폴더에서 `docker compose up -d`로 다시 만들어야 합니다.

## 3. HTTPS 주소 만들기 (Tailscale)

1. 서버에 Tailscale 설치 후 로그인: `curl -fsSL https://tailscale.com/install.sh | sh && sudo tailscale up`
2. [Tailscale 관리 화면](https://login.tailscale.com/admin/dns)의 DNS 메뉴에서 **MagicDNS**와 **HTTPS Certificates**를 켠다.
3. 서버에서 8787 포트를 HTTPS로 연다:

   ```sh
   sudo tailscale serve --bg 8787
   tailscale serve status       # https://rock5t.<tailnet 이름>.ts.net 주소가 보인다
   ```

4. 휴대폰에서 Tailscale 앱을 켜고, 브라우저로 `https://rock5t.<tailnet>.ts.net/healthz`를 열어 `ok`가 나오는지 확인한다.

`tailscale serve`는 tailnet 안에서만 열립니다. 인터넷 전체에 여는 `tailscale funnel`은 쓰지 마세요.

## 4. 앱 설치

PC에서:

```sh
cd ember/android
./gradlew assembleDebug                 # Windows: gradlew.bat assembleDebug
```

만들어진 `app/build/outputs/apk/debug/app-debug.apk`를 휴대폰에 설치합니다.

- **USB로**: 휴대폰의 개발자 옵션에서 USB 디버깅을 켜고 `adb install -r app/build/outputs/apk/debug/app-debug.apk`
- **파일로**: APK를 휴대폰에 옮겨 열고, "출처를 알 수 없는 앱 설치"를 허용

Android Studio에서 `android/` 폴더를 열고 ▶ 실행해도 됩니다.

## 5. 앱 설정과 위젯

1. 앱을 열고 **서버 추가**
   - 이름: 비우면 주소의 호스트 이름
   - 서버 주소: `https://rock5t.<tailnet>.ts.net` (3장 주소)
   - 토큰: 2.1절의 `EMBER_TOKEN`
   - 경고 온도: 이 온도 이상이면 주황색과 "쓰로틀링 중" 표시 (기본 80°)
2. 저장하면 바로 한 번 갱신됩니다. 카드에 온도가 보이면 성공입니다.
3. 서버가 여러 대면 2~3장을 서버마다 하고, 앱에서 서버를 계속 추가합니다.
4. **위젯 놓기**: 홈 화면 빈 곳을 길게 누름 → 위젯 → Ember → 놓으면 서버 고르는 화면이 뜹니다.
   - 2×2: 온도·부하만, 4×2 이상으로 늘리면 오른쪽에 서비스 목록
   - 다른 서버로 바꾸려면 위젯을 길게 눌러 설정(연필 아이콘)을 누릅니다
   - 서버마다 위젯을 하나씩 놓을 수 있습니다
5. 갱신 주기는 앱의 **설정**에서 15/30/60분 중에 고릅니다. 위젯의 ⟳ 버튼은 바로 갱신합니다.

> 휴대폰 제조사의 배터리 절약 기능이 백그라운드 작업을 막으면 위젯이 제때 갱신되지 않습니다.
> 설정 → 앱 → Ember → 배터리에서 "제한 없음"(또는 최적화 안 함)으로 바꾸세요.

## 6. 다시 시작 기능 켜기 (선택)

기본은 꺼져 있습니다. 켜기 전에 아래 위험을 읽어 주세요.

**왜 기본이 꺼짐인가.** 에이전트는 Docker 소켓을 직접 쓰지 않고 docker-socket-proxy를 거칩니다.
기본 설정(`POST=0`)은 조회(GET)만 허용해서, 토큰이 새어도 컨테이너 상태를 보는 것 말고는 할 수 없습니다.
그런데 이 프록시는 **"다시 시작만" 허용하는 설정이 없습니다.** 다시 시작을 위해 `POST=1`을 켜면
컨테이너 생성, exec(컨테이너 안에서 명령 실행), 삭제까지 함께 열립니다 (직접 확인함).
즉 켜면 **에이전트 토큰 = 서버 관리자 권한에 가까워집니다.** 에이전트 자체는 허용 목록에 있는
서비스의 다시 시작만 하지만, 에이전트 컨테이너가 뚫리면 프록시로 무엇이든 할 수 있습니다.

그래도 켜려면 `.env`에서:

```sh
EMBER_RESTARTABLE=portfolio,booking,agent,bot   # 앱에서 다시 시작을 허용할 서비스 (ember.name 기준)
EMBER_DOCKER_POST=1
```

```sh
docker compose up -d
```

앱의 서비스 상세 화면에 **다시 시작** 버튼이 생깁니다 (확인 대화상자를 거침). 같은 서비스는 1분에 한 번만 됩니다.
켜 두는 동안에는 토큰을 길게 유지하고, `tailscale serve`로만 열고, 포트를 공유기에서 열지 마세요.

## 7. 업데이트

```sh
cd ember && git pull
cd deploy && docker compose up -d --build
```

앱은 4장처럼 다시 빌드해서 덮어 설치합니다 (`adb install -r`). 등록한 서버와 토큰은 그대로 남습니다.

## 8. 문제 해결

| 증상 | 확인할 것 |
|---|---|
| 앱/위젯에 "연결 안 됨" | 휴대폰 Tailscale이 켜져 있는지, 브라우저로 `https://.../healthz`가 열리는지, 서버에서 `docker compose ps` |
| "설정 확인 필요" / "토큰이 맞지 않습니다" | 앱의 서버 편집에서 토큰을 `.env`의 `EMBER_TOKEN`과 같게 다시 입력 |
| 온도가 `--°` | 2.3절. Docker Desktop(Windows/Mac)에서는 온도 센서가 없어서 항상 `--°`입니다 |
| 서비스 "목록 없음" | 에이전트가 프록시에 닿지 않음. `docker compose logs ember-agent docker-proxy` |
| 서비스가 하나도 안 보임 | 2.4절 라벨. `docker ps --filter label=ember.show=true`로 확인 |
| 그래프가 비어 있음 | 기록은 에이전트 메모리에 1분마다 쌓이고, 에이전트를 다시 띄우면 비워집니다. 몇 분 기다리세요 |
| 다시 시작 버튼이 없음 | 그 서비스가 `EMBER_RESTARTABLE`에 없음 (6장) |
| 다시 시작하면 "프록시가 막고 있습니다" | `EMBER_DOCKER_POST=1`이 아님 (6장) |
| 위젯이 오래된 값("35분 전") | 5장의 배터리 설정. 위젯 ⟳로 바로 갱신되는지 확인 |
| `exec format error`로 에이전트가 계속 재시작 | 서버 아키텍처와 빌드 플랫폼이 다름. 2.1절의 `platforms` |

로그 보기: `docker compose logs -f ember-agent`
