package com.jeeklee.archfixture.upload.infrastructure.persistence;

import org.springframework.data.repository.Repository;

public interface JpaUploadRepository extends Repository<UploadJpaEntity, Long> {}
