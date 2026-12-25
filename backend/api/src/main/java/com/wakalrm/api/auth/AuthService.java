package com.wakalrm.api.auth;

import com.wakalrm.api.common.ApiException;
import com.wakalrm.api.security.JwtService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
public class AuthService {

    private static final Pattern E164_PHONE_PATTERN = Pattern.compile("^\\+[1-9][0-9]{7,14}$");

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final Clock clock;

    public AuthService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService,
            Clock clock
    ) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.clock = clock;
    }

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        String normalizedEmail = request.email().trim().toLowerCase(Locale.ROOT);
        String trimmedUsername = request.username().trim();
        String normalizedPhone = normalizePhone(request.phoneNumber());
        boolean allowEmergencyCalls = Boolean.TRUE.equals(request.allowEmergencyCalls());

        if (normalizedPhone != null && !E164_PHONE_PATTERN.matcher(normalizedPhone).matches()) {
            throw ApiException.badRequest("Phone number must follow E.164 format (e.g. +359888123456)");
        }
        if (allowEmergencyCalls && normalizedPhone == null) {
            throw ApiException.badRequest("Phone number is required when allowEmergencyCalls is enabled");
        }
        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw ApiException.conflict("An account with this email already exists");
        }
        if (userRepository.existsByUsernameIgnoreCase(trimmedUsername)) {
            throw ApiException.conflict("Username is already taken");
        }

        UserEntity user = new UserEntity(
                normalizedEmail,
                trimmedUsername,
                passwordEncoder.encode(request.password()),
                normalizedPhone,
                allowEmergencyCalls,
                Instant.now(clock)
        );
        UserEntity saved = userRepository.save(user);
        String token = jwtService.generateToken(saved);
        return AuthResponse.bearer(token, saved);
    }

    @Transactional(readOnly = true)
    public AuthResponse login(LoginRequest request) {
        String normalizedEmail = request.email().trim().toLowerCase(Locale.ROOT);
        UserEntity user = userRepository.findByEmailIgnoreCase(normalizedEmail)
                .orElseThrow(() -> ApiException.unauthorized("Invalid email or password"));

        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            throw ApiException.unauthorized("Invalid email or password");
        }

        String token = jwtService.generateToken(user);
        return AuthResponse.bearer(token, user);
    }

    @Transactional(readOnly = true)
    public UserProfileResponse getCurrentUser(UUID userId) {
        UserEntity user = userRepository.findById(userId)
                .orElseThrow(() -> ApiException.notFound("User not found"));
        return UserProfileResponse.from(user);
    }

    @Transactional
    public UserProfileResponse updateProfile(UUID userId, UpdateProfileRequest request) {
        UserEntity user = userRepository.findById(userId)
                .orElseThrow(() -> ApiException.notFound("User not found"));

        String effectivePhone = request.phoneNumber() != null
                ? normalizePhone(request.phoneNumber())
                : user.getPhoneNumber();
        boolean effectiveAllowCalls = request.allowEmergencyCalls() != null
                ? request.allowEmergencyCalls()
                : user.isAllowEmergencyCalls();

        if (effectivePhone != null && !E164_PHONE_PATTERN.matcher(effectivePhone).matches()) {
            throw ApiException.badRequest("Phone number must follow E.164 format (e.g. +359888123456)");
        }
        if (effectiveAllowCalls && effectivePhone == null) {
            throw ApiException.badRequest("Phone number is required when allowEmergencyCalls is enabled");
        }

        user.setPhoneNumber(effectivePhone);
        user.setAllowEmergencyCalls(effectiveAllowCalls);
        UserEntity saved = userRepository.save(user);
        return UserProfileResponse.from(saved);
    }

    private static String normalizePhone(String rawPhone) {
        if (rawPhone == null) {
            return null;
        }
        String trimmed = rawPhone.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
