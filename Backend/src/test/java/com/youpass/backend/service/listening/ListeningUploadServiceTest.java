package com.youpass.backend.service.listening;

import com.youpass.backend.entity.TestGroup;
import com.youpass.backend.exception.business.ResourceNotFoundException;
import com.youpass.backend.repository.TestGroupRepository;
import com.youpass.backend.repository.listening.ListeningUploadTaskRepository;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;
import java.util.Optional;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ListeningUploadServiceTest {
    @Test void missingTargetAndWrongSkillDoNotCreateTasks() {
        var tasks = mock(ListeningUploadTaskRepository.class);
        var groups = mock(TestGroupRepository.class);
        var service = new ListeningUploadService(tasks, new ObjectMapper(), groups);
        when(groups.findById(1L)).thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class, () -> service.initUploadTask("test.docx", 1L));
        var group = new TestGroup();
        group.setSkillType("reading");
        when(groups.findById(1L)).thenReturn(Optional.of(group));
        assertThrows(IllegalArgumentException.class, () -> service.initUploadTask("test.docx", 1L));
        verifyNoInteractions(tasks);
    }
}
