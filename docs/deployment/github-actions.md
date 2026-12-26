# AWS GitHub Actions 자동배포

NOCK NOCK의 Java 21 앱을 ECR과 SSM으로 EC2에 배포한다.
기존 MySQL 데이터와 Caddy 인증서는 서버의 Docker 볼륨에 유지한다.

## 배포 동작

1. `main` push 또는 `main`에서 수동 실행 시에만 배포한다.
2. 배포 스크립트 테스트와 Java 21 전체 `gradlew build`가 통과해야 AWS 인증을 진행한다.
3. OIDC로 단기 AWS 자격 증명을 받아 ECR에 이미지를 올린다.
4. 태그는 커밋 SHA, 실행 ID, 재실행 횟수를 포함한다. 실행에는 ECR digest를 사용한다.
5. 같은 커밋의 Compose 2개, Caddyfile, 서버 스크립트만 작은 압축 묶음으로 SSM에 보낸다.
6. 서버에서 후보 설정 검사, 이미지 받기를 먼저 수행한다.
7. `/opt/nocknock/.env`의 APP_IMAGE와 실행 설정을 갱신하고 앱과 Caddy를 실행한다.
   앱 컨테이너는 `/api/v1/health/ready`의 HTTP 200으로 DB와 심사 실행기 준비 상태를 확인한다.
8. HTTPS `/api/v1/users/me`가 토큰 없는 요청에 401을 반환하는지 확인한다.
9. 적용 후 명령 실패, HTTPS 확인 실패, 처리 가능한 종료 신호 시 이전 앱과 설정 복원을 시도한다.
10. 복원해도 배포 작업은 실패 상태를 유지한다. 복원까지 실패하면 서버의 보호된 복구 폴더를 보존한다.

GitHub와 서버 파일 잠금으로 자동배포 중복 실행을 제어한다.
단일 EC2에서 앱과 Caddy를 교체하므로 짧은 중단이 있을 수 있으며 무중단 배포가 아니다.
MySQL 컨테이너 재생성, SQL 실행, DB 데이터 롤백, Docker 볼륨 삭제는 수행하지 않는다.
DB 스키마나 MySQL 운영 설정 변경이 필요하면 별도로 검토하고 적용한다.

## GitHub Repository Variables

저장소 Settings → Secrets and variables → Actions → Variables에 등록한다.

| 이름 | 값 예시 |
| --- | --- |
| `AWS_REGION` | `ap-northeast-2` |
| `AWS_ROLE_ARN` | `arn:aws:iam::<계정ID>:role/nocknock-github-deploy` |
| `ECR_REPOSITORY_URI` | `<계정ID>.dkr.ecr.ap-northeast-2.amazonaws.com/nocknock-be` |
| `EC2_INSTANCE_ID` | `i-실제인스턴스ID` |

이 값들은 식별자다. DB 비밀번호와 SSH 개인 키를 여기에 넣지 않는다.
DB 비밀번호는 기존 EC2 `.env`에 유지한다. `.env`를 Git이나 배포 묶음에 포함하지 않는다.

## 실제 실행 전에 필요한 AWS 준비

- 서울 리전에 비공개 ECR 저장소 `nocknock-be`를 생성한다. 태그 불변성을 사용할 수 있다.
- ECR 이미지 보관 수를 관리하는 수명 주기 정책을 정한다. ECR 저장 공간은 과금 대상이다.
- EC2에 SSM Agent, AWS CLI v2, Python 3, curl, flock, Docker Compose가 있어야 한다.
- EC2 인스턴스 역할에 `AmazonSSMManagedInstanceCore`와 해당 ECR 저장소 이미지 읽기 권한을 부여한다.
- SSM의 관리 노드 목록에서 현재 EC2가 온라인인지 확인한다.
- GitHub OIDC 공급자와 배포 역할을 생성한다.
- 배포 역할의 신뢰는 이 저장소의 main으로 제한한다. audience는 `sts.amazonaws.com`이다.
- 2026년 7월 15일 이후 생성된 GitHub 저장소는 기본 subject에 owner/repository ID가 포함될 수 있다.
  현재 저장소의 실제 OIDC subject 형식을 확인한 뒤 IAM 신뢰 정책을 작성해야 한다.
  이름만 사용한 오래된 예제를 무조건 붙여넣지 않는다.
- GitHub 배포 역할에는 해당 ECR push/describe 권한과 특정 EC2에 대한 SSM SendCommand,
  명령 결과 조회 권한을 부여한다. AdministratorAccess는 필요하지 않다.
- EC2에서 현재 앱, MySQL, Caddy가 동작하고 초기 SQL이 이미 적용되어 있어야 한다.

이 설정을 완료하기 전에는 실제 배포 검증이 끝난 것이 아니다.

## 로컬 검사

BE 루트에서 실행한다.

```bash
bash -n scripts/deploy.sh
python3 -B -m unittest discover -s scripts/tests -v
actionlint .github/workflows/build.yml .github/workflows/deploy.yml
```

테스트는 가짜 AWS/Docker/curl 명령으로 서버 작업을 격리해 실행한다.
AWS 접속, 실제 EC2 변경, 기존 로컬 DB 변경은 하지 않는다.
실제 IAM 인증, ECR 업로드, SSM 실행은 AWS 연결 후 별도로 검증해야 한다.

## 활성화 순서

1. 로컬 검사 후 `deploy:` 타입으로 커밋한다.
2. AWS 권한과 저장소 변수를 연결한다.
3. 관련 배포 문서를 정리하고 배포 브랜치에서 develop으로 PR을 만든다.
4. 팀원 Approve와 CI 통과 후 Create a merge commit으로 머지한다.
5. develop에서 main으로 배포 PR을 만들고 리뷰와 CI를 통과시킨다.
6. main 머지 후 Deploy to EC2 작업의 실제 성공과 HTTPS 응답을 확인한다.

## 실패 시 확인

- GitHub 로그에 나온 SSM command ID로 AWS Systems Manager → Run Command 결과를 확인한다.
- 자동배포 중에는 같은 서버 파일을 수동으로 수정하지 않는다.
- `Rollback succeeded`여도 새 버전 배포는 실패다. 원인을 수정한 후 다시 배포한다.
- `ROLLBACK FAILED`이면 서버에 직접 접속해 앱 상태와 출력된 복구 폴더를 확인한다.
- SIGKILL, 서버 전원 장애, 디스크 장애 등은 스크립트가 복원을 완료하지 못할 수 있다.
- 서버의 `.env`, 인증서, DB 데이터는 백업 대상이며 이미지 롤백이 DB 백업을 대신하지 않는다.

## DB 백업·복원

백업 생성, 서버 외부 보관, 별도 MySQL 복원 검증과 장애 시 복구 절차는
[DB 백업·복원 안내](database-backup.md)를 따른다.

EC2 백업을 Mac으로 복사하고 별도 MySQL 8.4에 복원하여
테이블 12개, 품목 4개, 추천 칩 22개, 판별 키워드 15개와
회원·인증 토큰 레코드 개수를 확인했다.

정기 자동 백업은 아직 구성하지 않았다.
앱 이미지·설정 복원과 DB 데이터 복구는 별개의 작업이다.

## Gemini 환경 변수 설정 및 배포 순서

`compose.yaml`은 `GEMINI_API_KEY`를 필수 값으로 받아 앱 컨테이너에 전달한다.
키 누락 또는 빈 값은 후보 Compose 설정 렌더링 단계에서 배포를 중단시킨다.
이 단계는 복구 백업 생성, 이미지 다운로드, 실행 설정 복사 및 앱 교체보다 앞이므로
기존 실행 앱과 설정은 변경하지 않는다.

1. 진행 중인 자동배포가 없는지 확인한 뒤 EC2에 접속한다.
2. 서버 `/opt/nocknock/.env`에 실제 `GEMINI_API_KEY`를 설정하고 파일 접근 권한을 제한한다.
   기존 DB 비밀번호, 도메인 및 이미지 설정은 유지한다. 키를 Git, PR, 채팅 또는 로그에 기록하지 않는다.
3. 키가 서버에 저장된 뒤 `deploy/gemini-runtime`의 설정 변경을 `develop`에 반영한다.
   이미 반영됐다면 다음 단계로 진행한다. `develop` 머지는 서버 배포를 실행하지 않는다.
4. `develop`에서 `main`으로 배포 PR을 작성하고 팀원 승인 후 머지한다.
   `main` push가 Deploy to EC2 워크플로를 자동 실행하므로 서버 키 설정을 먼저 완료해야 한다.
   `main` 수동 배포 실행 전에도 같은 조건을 확인한다.
5. 자동배포가 새 Compose와 앱 이미지를 적용하며 컨테이너를 재생성한다.
   키를 파일에 저장하는 것만으로 기존 앱 환경이 변경되지는 않는다.
   이후 키만 교체할 때도 앱 컨테이너 재생성이 필요하며 `docker compose restart`만으로는 반영되지 않는다.
6. `/api/v1/health/ready`가 200인지 확인한 다음 테스트 계정으로 실제 품목 판별과 상품 심사를 검증한다.
   키의 컨테이너 전달과 readiness 성공은 Gemini 키의 유효성 또는 실제 호출 성공을 보장하지 않는다.
   상품이 있는 품목과 예산 안에 들어오는 후보를 사용하며 판별의 키워드 대체 성공과 실제 Gemini 호출을 구분한다.

현재 코드는 기본 모델 설정을 사용하며 이번 Compose 변경은 키만 전달한다.
모델 변경이 필요하면 심사 담당자와 모델을 확정하고 별도 환경 변수 전달 설정을 추가한다.
2026-12-26 서버에서 상품 시드 적용 후 재심사, 지원서 생성 및
필수 조건 판정 근거 확인까지 수행하여 Gemini 상품 심사 정상 흐름을 검증했다.

프론트 브라우저 연동과 품목 판별의 LLM 경로 확인은 별도 검증 대상이다.

상세 결과와 검증 범위는
[서버 배포 및 Gemini 상품 심사 검증 결과](verification-2026-12-26.md)를 참고한다.

## CORS 설정

- Compose 실행 시 CORS_ALLOWED_ORIGINS를 명시해야 한다.
- 값이 누락되거나 비어 있으면 Compose 설정 검사를 실패 처리한다.
- 현재 프론트 개발 Origin은 http://localhost:5173이다.
- 프론트 배포 주소가 정해지면 해당 Origin을 명시적으로 추가한다.
- 배포 후 실제 Origin으로 preflight 요청을 보내 허용 여부를 확인한다.

## HTTPS 검사와 배포 시간 제한

- Compose가 해석한 API_DOMAIN으로 HTTPS를 확인한다.
- 인증서 검증을 유지하며 해당 EC2의 Caddy와 공개 HTTPS 경로를 각각 확인한다.
- 적용 후에는 후보 도메인, 복원 후에는 이전 도메인을 사용한다.
- 두 검사 모두 토큰 없는 요청에 401을 반환해야 통과한다.
- 서버 잠금 대기는 60초, 준비 단계는 총 600초로 제한한다.
- 앱 적용 명령은 210초, Caddy 적용 명령은 90초로 제한한다.
- HTTPS 확인은 최대 10회이며 각 요청은 최대 10초로 제한한다.
- SSM 실행 제한은 2400초, Python 결과 대기는 2700초로 설정한다.
- AWS CLI 호출은 30초로 제한한다.
- GitHub 배포 단계는 50분, 전체 작업은 90분으로 제한한다.
- 배포 스크립트 테스트·앱 빌드·이미지 게시 단계는 각각 5분·20분·10분으로 제한한다.
- 준비 실패 시 설정을 유지하고, 적용 실패 시 복원을 시도한다.
- 시간 초과·상태 조회 실패 후에는 SSM command ID와 EC2 상태를 확인하고 재실행한다.
- PR #42의 실제 SSM 기반 자동배포 성공을 확인했다.
- 실환경 장애 시 이전 버전 복원 검증은 별도로 진행한다.

## 롤백 및 복구 보류

상세 동작과 수동 복구 절차는
[롤백·복구 안내](rollback-recovery.md)를 따른다.

- 중지된 앱과 Caddy도 조회하여 이전 이미지를 확인한다.
- 후보 다운로드 전에 실제 Caddy 이미지 ID를 복구용 로컬 태그로 보존한다.
- 롤백 후 앱·Caddy의 실제 이미지 ID, 실행 상태와 HTTPS를 확인한다.
- 설정 변경 전에 복구 표시를 생성한다.
- 복원 실패 시 표시와 백업·복구 이미지를 유지하고 다음 배포를 차단한다.
- Caddy 다운로드가 완료되지 않은 경우에도 서버 확인 전 재배포를 보류한다.
- 복구 표시나 보호 폴더를 임의로 삭제해 차단을 우회하지 않는다.
- 실제 EC2 자동배포 성공은 확인했다.
- 배포 실패를 유발한 뒤 이전 버전으로 복구하는 실환경 검증은 아직 수행하지 않았다.

## 공식 문서

- [GitHub OIDC와 AWS](https://docs.github.com/en/actions/how-tos/secure-your-work/security-harden-deployments/oidc-in-aws)
- [GitHub OIDC subject 형식](https://docs.github.com/en/actions/reference/security/oidc)
- [AWS Systems Manager Run Command](https://docs.aws.amazon.com/systems-manager/latest/userguide/run-command.html)
- [Amazon ECR 이미지 업로드](https://docs.aws.amazon.com/AmazonECR/latest/userguide/image-push.html)
