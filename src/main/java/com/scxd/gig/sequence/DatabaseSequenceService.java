package com.scxd.gig.sequence;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 数据库序列兜底服务。
 * 独立成 Bean，保证 {@link Transactional} 通过代理生效，行锁在事务内持有。
 */
@Service
@RequiredArgsConstructor
public class DatabaseSequenceService {

    private final BizSequenceRepository bizSequenceRepository;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public long next(String name) {
        BizSequence sequence = bizSequenceRepository.findForUpdate(name).orElseGet(() -> {
            BizSequence created = new BizSequence();
            created.setSeqName(name);
            created.setCurrentValue(0L);
            return bizSequenceRepository.save(created);
        });
        long next = sequence.getCurrentValue() + 1;
        sequence.setCurrentValue(next);
        bizSequenceRepository.save(sequence);
        return next;
    }
}
