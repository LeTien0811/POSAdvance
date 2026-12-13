package com.posadvance.platform.document.internal.repository;

import com.posadvance.platform.document.internal.entity.DocumentFile;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DocumentFileRepository extends JpaRepository<DocumentFile, String> {}
