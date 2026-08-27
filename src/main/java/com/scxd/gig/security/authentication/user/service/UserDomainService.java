package com.scxd.gig.security.authentication.user.service;


import com.scxd.gig.exception.ServiceException;
import com.scxd.gig.security.authentication.user.command.write.CreateUserCommand;
import com.scxd.gig.security.authentication.user.dto.UserResponseDTO;
import com.scxd.gig.security.authentication.user.infrastructure.UserRepository;
import com.scxd.gig.util.SecurityHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;



/**
 * 用户领域服务
 * 处理用户相关的业务逻辑和验证
 *
 * @author kevin
 */
@Service
@Transactional(readOnly = true)
public class UserDomainService {

    private final UserRepository userRepository;

    public UserDomainService(UserRepository userRepository) {
        this.userRepository = userRepository;
    }


    public void validateUserCreation(CreateUserCommand command) {
        if (userRepository.existsByUsernameAndDeletedFalse(command.getUsername())) {
            throw new ServiceException("用户名已存在");
        }
        if (userRepository.existsByEmailAndDeletedFalse(command.getEmail())) {
            throw new ServiceException("邮箱已存在");
        }
    }


    public UserResponseDTO getCurrentUser() {
        return userRepository.findById(SecurityHolder.currentUserId()).map(UserResponseDTO::of).orElse(null);
    }
}