<div align="center">
  <img src="docs/images/logo.svg" alt="Book-Eum 로고" width="264">
</div>

# Book-Eum Backend

**책의 분위기에 맞는 음악과 함께하는 독서 경험.** Book-Eum(북이음)의 Spring Boot REST API 서버입니다. EPUB 도서를 관리하고, 외부 AI 서버의 챕터 분석·음악 생성을 연결해 챕터별 플레이리스트를 제공합니다.

Capstone Design (1) · Team 2

[주요 기능](#주요-기능) · [시작하기](#시작하기) · [API](#api) · [프로젝트 구조](#프로젝트-구조) · [문제 해결](#문제-해결)

## 주요 기능

- **회원 인증**: 회원가입·로그인, BCrypt 비밀번호 해싱, JWT 액세스 토큰 발급
- **도서 관리**: EPUB 업로드, 제목 검색과 페이지네이션, 원본 다운로드, 도서 레코드 삭제
- **AI 연동**: 도서 등록 후 비동기 분석 요청, 챕터 분석 콜백 수신, 챕터별 음악 생성 요청
- **음악 제공**: 생성된 WAV 파일 저장·다운로드, 분위기와 음악 속성의 유사도에 따른 챕터별 추천

플레이리스트는 전체 AI 음악 풀에서 챕터당 최대 5곡을 선택합니다. 분위기 일치에 10점, 장르·악기·템포·키워드 교집합에 각각 3·2·2·1점을 부여하며, 점수가 양수인 곡을 내림차순으로 반환합니다. 조회할 때마다 계산하며 플레이리스트 자체는 DB에 저장하지 않습니다.

## 기술 스택

| 영역 | 구성 |
| --- | --- |
| 언어·빌드 | Java 21, Gradle Wrapper 8.14.3 |
| 서버 | Spring Boot 3.5.6, Spring Web, Validation |
| 데이터 | Spring Data JPA, Hibernate, MySQL, JSON 분석 데이터 |
| 인증 | Spring Security, JJWT 0.11.5, BCrypt |
| 외부 통신 | RestTemplate, Spring `@Async` |
| 관측·테스트 | Actuator, Micrometer Tracing(Brave), JUnit 5, Spring Boot Test |

## 처리 흐름

```mermaid
sequenceDiagram
    participant App as 클라이언트
    participant API as Backend
    participant DB as MySQL / 로컬 파일
    participant Text as 텍스트 분석 서버
    participant Music as 음악 생성 서버
    App->>API: POST /books/register (EPUB)
    API->>DB: 도서·EPUB 저장
    API-->>App: 201 Created
    API->>Text: POST /books/analyze (ISBN, 파일 경로)
    loop 챕터별 분석
        Text->>API: POST /books/analyze/callback
        API->>DB: 챕터 분석 저장
        API-->>Text: 200 OK
        API->>Music: POST /books/chapters/ai-music
        Music-->>API: WAV + X-Music-Metadata 헤더
        API->>DB: 음악 파일·메타데이터 저장
    end
    Text-->>API: 전체 챕터 수·분석 상태
    App->>API: GET /music/playlist/{isbn}
    API-->>App: 챕터별 음악 ID 목록
    App->>API: GET /music/{musicId}/download
    API-->>App: WAV 파일
```

도서 등록 응답은 분석·음악 생성 완료를 의미하지 않습니다. 위 흐름의 분석 요청과 음악 생성 요청은 비동기로 수행됩니다.

## 시작하기

### 준비 사항

- JDK 21 (`JAVA_HOME`도 JDK 21로 지정)
- 실행 중인 MySQL 및 사용할 데이터베이스·접속 계정
- 의존성 다운로드를 위한 네트워크 연결
- 전체 AI 흐름을 사용할 경우 텍스트 분석 서버와 음악 생성 서버

이하 명령은 **이 저장소의 루트(`backend/`)** 에서 실행합니다. Gradle은 별도로 설치하지 않아도 됩니다.

### 1. 데이터베이스 준비

MySQL에서 개발용 데이터베이스를 생성하고 해당 DB에 접근할 계정을 준비합니다.

```sql
CREATE DATABASE book_eum CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
```

### 2. 로컬 설정 작성

`src/main/resources/application.properties`는 Git 추적에서 제외되어 있으며 저장소에 포함되지 않습니다. 디렉터리와 파일을 만든 뒤 아래 예제를 입력합니다.

```bash
mkdir -p src/main/resources
```

```properties
server.port=8080

spring.datasource.url=jdbc:mysql://localhost:3306/book_eum?characterEncoding=UTF-8
spring.datasource.username=${DB_USERNAME}
spring.datasource.password=${DB_PASSWORD}
spring.jpa.hibernate.ddl-auto=update

jwt.secret-key=${JWT_SECRET_KEY}
jwt.access-token-expiration-ms=3600000

ai.base-url=http://localhost:8000
ai.analysis.request=/books/analyze

app.storage.epub-dir=./data/epub
spring.servlet.multipart.max-file-size=50MB
spring.servlet.multipart.max-request-size=50MB
```

이 값들은 로컬 개발용 예제입니다. `ddl-auto=update`는 엔티티에 따라 DB 스키마를 변경합니다. `50MB`는 예제에서 지정한 업로드 한도이며, EPUB 경로의 코드 기본값은 `./data/epub`입니다.

같은 터미널에서 환경 변수를 설정합니다. JWT 키는 Base64로 인코딩된 32바이트 이상의 키를 사용합니다.

```bash
export DB_USERNAME='your_db_user'
export DB_PASSWORD='your_db_password'
export JWT_SECRET_KEY="$(openssl rand -base64 32)"
```

> [!NOTE]
> JWT 키를 바꾸면 기존 토큰 검증에 실패합니다. 재시작 후에도 기존 토큰을 사용하려면 동일한 키를 유지하세요. `.env`를 자동으로 읽는 설정은 없으므로 환경 변수는 실행 프로세스에 직접 전달해야 합니다.

### 3. AI 서버 연결

워크스페이스의 `ai-text-analysis/`와 `ai-music/`는 별도 Python 서비스입니다. 백엔드 빌드에 포함되지 않습니다.

| 연결 지점 | 설정 위치·조건 |
| --- | --- |
| 텍스트 분석 요청 | `ai.base-url` + `ai.analysis.request` |
| 분석 콜백 | 텍스트 서버 `app.py`의 `JAVA_ANALYSIS_CALLBACK_URL` (현재 `http://localhost:8080/books/analyze/callback`) |
| 음악 생성 요청 | `AIMusicGenerateService`의 `GCP_IP`, `GCP_URL` 상수 |
| 음악 저장 위치 | `AIMusicGenerateService`의 `MUSIC_POOL_PATH` 상수 |

**음악 생성 서버 주소와 음악 저장 경로는 현재 Java 코드에 고정되어 있습니다.** 실행 환경에 맞게 위 상수를 수정해야 하며, `application.properties`로 변경할 수 없습니다. 텍스트 분석 서버와 음악 생성 서버의 기본 실행 포트가 모두 8000이므로 같은 호스트에서 실행한다면 포트와 호출 주소를 조정하세요.

텍스트 분석 요청의 `file_url`은 HTTP 다운로드 URL이 아닌 **EPUB의 로컬 절대 경로**입니다. 텍스트 분석 서버도 같은 경로의 파일을 읽을 수 있어야 합니다. 호스트가 다르면 동일한 경로로 공유 스토리지를 마운트하는 등의 구성이 필요합니다.

### 4. 실행

```bash
./gradlew bootRun
```

Windows에서는 `gradlew.bat bootRun`을 사용합니다. 위 설정 기준 API 주소는 `http://localhost:8080`이며, 상태 확인은 다음과 같이 할 수 있습니다.

```bash
curl http://localhost:8080/actuator/health
```

> [!IMPORTANT]
> 현재 `SecurityConfig`는 모든 요청을 `permitAll()`로 허용하고 CORS도 전체 origin 패턴을 허용합니다. JWT 발급·검증 코드는 있지만 API 접근에 인증을 강제하지 않습니다. 외부 배포 전 접근 제어와 CORS 정책을 조정해야 합니다.

## API

아래 표는 컨트롤러에 실제로 매핑된 엔드포인트입니다.

| 메서드 | 경로 | 설명 |
| --- | --- | --- |
| `POST` | `/users/signup` | 회원가입 및 액세스 토큰 발급 (`201`) |
| `POST` | `/users/login` | 로그인 및 액세스 토큰 발급 |
| `GET` | `/books/search?query=제목&page=0&size=10` | 제목 검색; 페이지는 0부터 시작 |
| `POST` | `/books/register` | 도서 등록 (`multipart/form-data`, `201`) |
| `GET` | `/books/{isbn}/content` | EPUB 다운로드 (`application/epub+zip`) |
| `DELETE` | `/books/{isbn}` | 도서 레코드 삭제 (`204`) |
| `POST` | `/books/analyze/callback` | AI 서버의 챕터 분석 결과 수신 |
| `GET` | `/music/playlist/{isbn}` | 챕터별 추천 음악 ID 조회 |
| `GET` | `/music/{musicId}/download` | 음악 다운로드 (`audio/wav`) |

`POST /books/chapters/ai-music`는 **외부 음악 생성 서버**의 API입니다. 백엔드 `AIMusicController`의 직접 생성 엔드포인트는 주석 처리되어 있습니다.

### 요청 예제

회원가입 필드는 `id`, `password`, `name`입니다. 아이디는 4~20자, 비밀번호는 8자 이상이며 특수문자를 포함해야 합니다.

```bash
curl -X POST http://localhost:8080/users/signup \
  -H 'Content-Type: application/json' \
  -d '{"id":"reader01","password":"Bookeum!123","name":"독자"}'
```

회원가입·로그인 응답에는 `user`와 `accessToken`이 포함됩니다. 로그인은 `/users/login`에 `id`, `password`를 JSON으로 전달합니다. JWT 필터는 `Authorization: Bearer <accessToken>` 헤더를 읽습니다.

도서 등록 필수 필드는 `isbn`, `title`, `author`, `epubFile`이며 `plot`은 선택 사항입니다.

```bash
curl -X POST http://localhost:8080/books/register \
  -F 'isbn=9780000000001' \
  -F 'title=샘플 도서' \
  -F 'author=샘플 작가' \
  -F 'plot=샘플 도서 소개' \
  -F 'epubFile=@/path/to/book.epub;type=application/epub+zip'

curl --get http://localhost:8080/books/search \
  --data-urlencode 'query=샘플' --data 'page=0' --data 'size=10'

curl http://localhost:8080/music/playlist/9780000000001
curl -o music.wav http://localhost:8080/music/1/download
```

플레이리스트 응답에는 `isbn`, `title`, `totalChapters`, `totalMusic`, `chapterPlaylist`가 포함됩니다. 각 챕터 항목은 `chapterNum`과 `musics`를 가지며, `musics`는 `{"id":1}` 형태의 음악 ID 목록입니다.

## 프로젝트 구조

```text
.
├── build.gradle
├── gradle/wrapper/                # Gradle Wrapper
├── docs/images/                   # README 로고
└── src/
    ├── main/
    │   ├── java/BukkeuBukkeu/Book_Eum/
    │   │   ├── aiclient/          # AI 분석 HTTP 클라이언트
    │   │   ├── auth/              # JWT 발급·검증·인증 필터
    │   │   ├── config/            # Security, CORS, RestTemplate
    │   │   ├── controller/        # 사용자·도서·음악·플레이리스트 API
    │   │   ├── domain/            # 도서·챕터·음악·사용자 엔티티
    │   │   ├── dto/               # 요청·응답 모델
    │   │   ├── repository/        # JPA 저장소
    │   │   └── service/           # 비즈니스 로직·AI 연동·파일 저장
    │   └── resources/             # 로컬에서 생성하는 설정 디렉터리
    └── test/                      # Spring 컨텍스트 로딩 테스트
```

헤더 로고는 Android 클라이언트의 `deepgreenlogo.xml` 벡터를 SVG로 옮긴 것입니다.

## 빌드와 테스트

```bash
./gradlew test
./gradlew bootJar
java -jar build/libs/Book-Eum-0.0.1-SNAPSHOT.jar
```

현재 테스트는 `@SpringBootTest`의 컨텍스트 로딩 테스트 한 개입니다. 테스트와 JAR 실행에도 DB 접속 정보와 필수 설정이 필요합니다. 외부 AI 연동 전체를 검증하는 테스트는 포함되어 있지 않습니다.

## 문제 해결

| 증상 | 확인 사항 |
| --- | --- |
| Java·Gradle 실행 오류 | `java -version`과 `JAVA_HOME`이 JDK 21을 가리키는지 확인 |
| `Could not resolve placeholder` | 로컬 설정 파일과 환경 변수, `jwt.*`, `ai.*` 필수 설정 확인 |
| DB 연결 실패 | MySQL 실행 상태, DB 생성 여부, 접속 계정·권한 확인 |
| 업로드 크기 초과 | `spring.servlet.multipart.max-file-size`, `max-request-size` 조정 |
| 분석 서버에서 EPUB을 찾지 못함 | `file_url`의 절대 경로를 분석 서버에서도 읽을 수 있는지 확인 |
| 음악 생성·저장 실패 | `GCP_URL`, `MUSIC_POOL_PATH`, 디렉터리 쓰기 권한과 AI 응답 헤더 확인 |
| 음악 메타데이터 역직렬화 실패 | Python 음악 서버는 `batch_size`를 보내지만 Java 응답 DTO에는 해당 필드가 없음. 양쪽 스키마 또는 알 수 없는 필드 처리 정책 조정 필요 |
| 플레이리스트 조회 `400` | 해당 도서의 챕터 분석과 음악 후보 데이터가 준비되어 있는지 확인 |
| 외부 AI 요청 시간 초과 | 현재 HTTP 연결 제한은 10초, 응답 읽기 제한은 5분. AI 처리 시간과 서버 로그 확인 |
