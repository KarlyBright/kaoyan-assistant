package com.frontier.kaoyan.backend.identity;

import com.frontier.kaoyan.backend.common.support.ClockProvider;
import com.frontier.kaoyan.backend.config.AppProperties;
import jakarta.annotation.PostConstruct;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import com.frontier.kaoyan.backend.common.api.ApiException;

@Service
public class DemoIdentityService {

    private final AppUserRepository appUserRepository;
    private final AppProperties appProperties;
    private final ClockProvider clockProvider;

    public DemoIdentityService(
        AppUserRepository appUserRepository,
        AppProperties appProperties,
        ClockProvider clockProvider
    ) {
        this.appUserRepository = appUserRepository;
        this.appProperties = appProperties;
        this.clockProvider = clockProvider;
    }

    @PostConstruct
    public void ensureDemoUser() {
        String userId = appProperties.getIdentity().getDemoUserId();
        if (appUserRepository.existsById(userId)) {
            return;
        }

        long now = clockProvider.now();
        AppUserEntity userEntity = new AppUserEntity();
        userEntity.setId(userId);
        userEntity.setNickname(appProperties.getIdentity().getDemoNickname());
        userEntity.setCreatedAt(now);
        userEntity.setUpdatedAt(now);
        appUserRepository.save(userEntity);
    }

    public String currentUserId() {
        ServletRequestAttributes attributes = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        if (attributes == null) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "请先登录");
        }

        HttpServletRequest request = attributes.getRequest();
        Object authUser = request.getAttribute(AuthInterceptor.AUTH_USER_REQUEST_KEY);
        if (authUser instanceof AuthenticatedUser authenticatedUser) {
            return authenticatedUser.userId();
        }

        throw new ApiException(HttpStatus.UNAUTHORIZED, "请先登录");
    }
}
