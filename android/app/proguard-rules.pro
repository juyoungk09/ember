# kotlinx.serialization 모델은 @Serializable 이 붙어 있어 기본 규칙으로 충분하다.
# Retrofit 인터페이스
-keep,allowobfuscation,allowshrinking interface dev.ember.data.EmberApi

# security-crypto가 쓰는 Tink는 컴파일 전용 errorprone 주석을 참조한다 (런타임에는 필요 없음)
-dontwarn com.google.errorprone.annotations.CanIgnoreReturnValue
-dontwarn com.google.errorprone.annotations.CheckReturnValue
-dontwarn com.google.errorprone.annotations.Immutable
-dontwarn com.google.errorprone.annotations.RestrictedApi
