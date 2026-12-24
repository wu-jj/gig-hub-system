package com.scxd.gig.security.authentication.user.service;


import com.scxd.gig.application.request.Request;
import com.scxd.gig.exception.ServiceException;
import com.scxd.gig.security.authentication.user.command.query.QueryUserCommand;
import com.scxd.gig.security.authentication.user.command.write.CreateUserCommand;
import com.scxd.gig.security.authentication.user.command.write.DeleteUserCommand;
import com.scxd.gig.security.authentication.user.domain.UserInfo;
import com.scxd.gig.security.authentication.user.domain.UserDutyChanged;
import com.scxd.gig.security.authentication.user.dto.UserAdminDTO;
import com.scxd.gig.security.authentication.user.dto.UserResponseDTO;
import com.scxd.gig.security.authentication.user.factory.UserInfoFactory;
import com.scxd.gig.security.authentication.user.infrastructure.UserRepository;
import org.springframework.data.domain.Page;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;

/**
 * 用户命令服务
 * 处理用户相关的写操作
 *
 * @author kevin
 */
@Service
@Transactional
public class UserCommandService {

    private final UserRepository userRepository;
    private final UserInfoFactory userInfoFactory;
    private final UserDomainService userDomainService;
    private final ApplicationEventPublisher events;

    public UserCommandService(UserRepository userRepository,
                              UserInfoFactory userInfoFactory,
                              UserDomainService userDomainService,
                              ApplicationEventPublisher events) {
        this.userRepository = userRepository;
        this.userInfoFactory = userInfoFactory;
        this.userDomainService = userDomainService;
        this.events = events;

    }


    public void createUser(CreateUserCommand command) {
        userDomainService.validateUserCreation(command);
        UserInfo userInfo = userInfoFactory.createUserInfo(command);
        userRepository.save(userInfo);
    }

    public Page<UserAdminDTO> getUser(Request<QueryUserCommand> command) {
        return userRepository.findAll(userRepository.toSpecification(command.body()), command.pageRequest())
                .map(UserAdminDTO::of);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void deleteUser(DeleteUserCommand command) {
        UserInfo userInfo = userRepository.findById(command.getUserId()).orElseThrow(() -> new ServiceException("用户不存在"));
        userInfo.deleteUser();
        userRepository.saveAndFlush(userInfo);
        events.publishEvent(new UserDutyChanged(userInfo.getId(), false));
    }
}
