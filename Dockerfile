FROM eclipse-temurin:21-jre@sha256:29a28010cbba870b62ada5c495c258393aef8476c9ba886059de4901024bbd6b
WORKDIR /app
# 바탕 이미지의 시스템 패키지를 빌드 때마다 최신 보안 패치로 올린다(Trivy가 찾은 glibc, shadow 등).
# pebble은 바탕 이미지에 들어 있는 서비스 관리 도구인데, 이 앱은 java로 바로 시작해서 쓰지 않는다. 취약점 경고만 남겨서 지운다.
RUN apt-get update \
    && DEBIAN_FRONTEND=noninteractive apt-get upgrade -y --no-install-recommends \
    && rm -rf /var/lib/apt/lists/* \
    && rm -f /usr/bin/pebble \
    && useradd --system --uid 10001 --no-create-home app
COPY build/libs/trendtaker.jar app.jar
USER 10001
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
