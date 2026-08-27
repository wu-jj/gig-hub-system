package com.scxd.gig.security.authentication.user.factory;

import com.scxd.gig.security.authentication.user.command.write.CreateUserCommand;
import com.scxd.gig.security.authentication.user.domain.UserInfo;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/**
 * 用户工厂
 *
 * @author kevin
 */
@Component
public class UserInfoFactory {

    private final PasswordEncoder passwordEncoder;

    public UserInfoFactory(PasswordEncoder passwordEncoder) {
        this.passwordEncoder = passwordEncoder;
    }

    public UserInfo createUserInfo(CreateUserCommand command) {
        return new UserInfo(
                command.getUsername(),
                passwordEncoder.encode(command.getPassword()),
                command.getNickname(),
                command.getEmail(),
                LocalDateTime.now(),
                LocalDateTime.now()

        );
    }
}