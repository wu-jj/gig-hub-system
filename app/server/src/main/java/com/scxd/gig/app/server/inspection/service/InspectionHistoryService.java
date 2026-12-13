package com.scxd.gig.app.server.inspection.service;

import com.scxd.gig.app.server.inspection.dto.InspectionHistoryDTO;
import com.scxd.gig.app.server.inspection.repository.InspectionHistoryRepository;
import com.scxd.gig.app.server.security.AppDirectorAccess;
import com.scxd.gig.debug.enums.InspectionResult;
import com.scxd.gig.exception.ServiceException;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 校验 App 检验员的数据范围与分页参数，读取本人检验历史。 */
@Service
@RequiredArgsConstructor
public class InspectionHistoryService {

    private final InspectionHistoryRepository repository;
    private final AppDirectorAccess access;

    @Transactional(readOnly = true)
    public Page<InspectionHistoryDTO> query(InspectionResult result, int page, int size) {
        var operator = access.requireInspectionHistory();
        if (page < 1 || size < 1 || size > 100 || (page - 1L) * size > Integer.MAX_VALUE) {
            throw new ServiceException("分页参数超出范围");
        }

        var pageRequest = PageRequest.of(page - 1, size);
        return repository.findByInspector(operator.workshopId(), operator.userId(), result, pageRequest);
    }
}
