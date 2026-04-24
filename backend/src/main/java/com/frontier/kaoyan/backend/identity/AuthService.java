package com.frontier.kaoyan.backend.identity;

import com.frontier.kaoyan.backend.common.api.ApiException;
import com.frontier.kaoyan.backend.common.support.ClockProvider;
import com.frontier.kaoyan.backend.common.support.IdGenerator;
import com.frontier.kaoyan.backend.identity.api.AuthResponse;
import com.frontier.kaoyan.backend.identity.api.AuthUserResponse;
import com.frontier.kaoyan.backend.identity.api.LoginRequest;
import com.frontier.kaoyan.backend.identity.api.RegisterRequest;
import com.frontier.kaoyan.backend.identity.api.UpdateUserProfileRequest;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

    private static final long SESSION_TTL_MS = 30L * 24 * 60 * 60 * 1000;

    private final AppUserRepository appUserRepository;
    private final AuthSessionRepository authSessionRepository;
    private final IdGenerator idGenerator;
    private final ClockProvider clockProvider;
    private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder();

    public AuthService(
        AppUserRepository appUserRepository,
        AuthSessionRepository authSessionRepository,
        IdGenerator idGenerator,
        ClockProvider clockProvider
    ) {
        this.appUserRepository = appUserRepository;
        this.authSessionRepository = authSessionRepository;
        this.idGenerator = idGenerator;
        this.clockProvider = clockProvider;
    }

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        String username = normalizeUsername(request.username());
        if (appUserRepository.existsByUsername(username)) {
            throw new ApiException(HttpStatus.CONFLICT, "用户名已存在");
        }

        long now = clockProvider.now();
        AppUserEntity user = new AppUserEntity();
        user.setId(idGenerator.nextId());
        user.setUsername(username);
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setNickname(request.nickname().trim());
        user.setAvatar("https://api.dicebear.com/7.x/avataaars/svg?seed=" + username);
        user.setSignature("坚持就是胜利！");
        user.setStatus("online");
        user.setTargetSchool("");
        user.setTargetMajor("");
        user.setExamSubjectsText("");
        user.setCreatedAt(now);
        user.setUpdatedAt(now);
        appUserRepository.save(user);

        return createSessionResponse(user, now);
    }

    @Transactional
    public AuthResponse login(LoginRequest request) {
        AppUserEntity user = appUserRepository.findByUsername(normalizeUsername(request.username()))
            .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "用户名或密码错误"));
        if (user.getPasswordHash() == null || !passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "用户名或密码错误");
        }
        return createSessionResponse(user, clockProvider.now());
    }

    @Transactional(readOnly = true)
    public AuthenticatedUser authenticate(String token) {
        AuthSessionEntity session = authSessionRepository.findById(token)
            .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "登录已失效，请重新登录"));
        if (session.getExpiresAt() < clockProvider.now()) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "登录已失效，请重新登录");
        }
        return new AuthenticatedUser(session.getUserId(), session.getToken());
    }

    @Transactional(readOnly = true)
    public AuthUserResponse getCurrentUser(String userId) {
        return toUserResponse(loadUser(userId));
    }

    @Transactional
    public AuthUserResponse updateProfile(String userId, UpdateUserProfileRequest request) {
        AppUserEntity user = loadUser(userId);
        if (request.nickname() != null && !request.nickname().isBlank()) {
            user.setNickname(request.nickname().trim());
        }
        if (request.avatar() != null) {
            user.setAvatar(request.avatar().trim());
        }
        if (request.signature() != null) {
            user.setSignature(request.signature().trim());
        }
        if (request.status() != null) {
            user.setStatus(request.status().trim());
        }
        if (request.targetSchool() != null) {
            user.setTargetSchool(request.targetSchool().trim());
        }
        if (request.targetMajor() != null) {
            user.setTargetMajor(request.targetMajor().trim());
        }
        if (request.examSubjects() != null) {
            user.setExamSubjectsText(String.join("|", request.examSubjects().stream().map(String::trim).filter(item -> !item.isBlank()).toList()));
        }
        user.setUpdatedAt(clockProvider.now());
        appUserRepository.save(user);
        return toUserResponse(user);
    }

    @Transactional
    public void logout(String token) {
        authSessionRepository.deleteById(token);
    }

    private AppUserEntity loadUser(String userId) {
        return appUserRepository.findById(userId)
            .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "用户不存在"));
    }

    private AuthResponse createSessionResponse(AppUserEntity user, long now) {
        String token = idGenerator.nextId() + idGenerator.nextId();
        AuthSessionEntity session = new AuthSessionEntity();
        session.setToken(token);
        session.setUserId(user.getId());
        session.setCreatedAt(now);
        session.setExpiresAt(now + SESSION_TTL_MS);
        authSessionRepository.save(session);
        return new AuthResponse(token, toUserResponse(user));
    }

    private AuthUserResponse toUserResponse(AppUserEntity user) {
        return new AuthUserResponse(
            user.getId(),
            user.getUsername(),
            user.getNickname(),
            user.getAvatar(),
            user.getSignature(),
            user.getStatus(),
            user.getTargetSchool(),
            user.getTargetMajor(),
            parseSubjects(user.getExamSubjectsText())
        );
    }

    public void syncPlanProfile(String userId, String targetSchool, String targetMajor, List<String> examSubjects) {
        AppUserEntity user = loadUser(userId);
        user.setTargetSchool(targetSchool == null ? "" : targetSchool.trim());
        user.setTargetMajor(targetMajor == null ? "" : targetMajor.trim());
        user.setExamSubjectsText(String.join("|", examSubjects == null ? List.of() : examSubjects.stream().map(String::trim).filter(item -> !item.isBlank()).toList()));
        user.setUpdatedAt(clockProvider.now());
        appUserRepository.save(user);
    }

    private List<String> parseSubjects(String examSubjectsText) {
        if (examSubjectsText == null || examSubjectsText.isBlank()) {
            return List.of();
        }
        return Arrays.stream(examSubjectsText.split("\\|"))
            .map(String::trim)
            .filter(item -> !item.isBlank())
            .toList();
    }

    private String normalizeUsername(String username) {
        return username.trim().toLowerCase(Locale.ROOT);
    }
}
