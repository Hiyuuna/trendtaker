package io.github.hiyuuna.trendtaker.web

import org.springframework.context.annotation.Configuration
import org.springframework.http.CacheControl
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer
import java.time.Duration

// 웹 빌드가 만든 /assets/ 파일은 이름에 내용 해시가 붙어서, 내용이 바뀌면 이름도 바뀐다.
// 그래서 1년 동안 다시 묻지 않고 써도 된다(immutable). index.html은 새 파일 이름을 알려 줘야 하니 여기에 넣지 않는다.
@Configuration
class StaticAssetCache : WebMvcConfigurer {
    override fun addResourceHandlers(registry: ResourceHandlerRegistry) {
        registry.addResourceHandler("/assets/**")
            .addResourceLocations("classpath:/static/assets/")
            .setCacheControl(CacheControl.maxAge(Duration.ofDays(365)).cachePublic().immutable())
    }
}
