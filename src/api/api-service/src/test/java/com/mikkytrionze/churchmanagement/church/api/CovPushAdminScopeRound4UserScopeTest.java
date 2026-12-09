package com.mikkytrionze.churchmanagement.church.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.church.api.request.AddChurchScopeRequest;
import com.mikkytrionze.churchmanagement.church.api.response.UserChurchScopeResponse;
import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.model.UserChurchScope;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.church.domain.repository.UserChurchScopeRepository;
import com.mikkytrionze.churchmanagement.shared.exception.ResourceNotFoundException;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

@ExtendWith(MockitoExtension.class)
class CovPushAdminScopeRound4UserScopeTest {

    @Mock
    private UserChurchScopeRepository scopeRepository;

    @Mock
    private ChurchRepository churchRepository;

    private UserChurchScopeController controller;

    @BeforeEach
    void setUp() {
        controller = new UserChurchScopeController(scopeRepository, churchRepository);
    }

    @Test
    void list_mapsStoredScopesToResponses() {
        when(scopeRepository.findByUserId(4L)).thenReturn(List.of(
                scope(1L, 4L, church(9L, "Chapel")),
                scope(2L, 4L, church(10L, "Annex"))));

        List<UserChurchScopeResponse> responses = controller.list(4L);

        assertEquals(2, responses.size());
        assertEquals(1L, responses.get(0).getId());
        assertEquals(4L, responses.get(0).getUserId());
        assertEquals(9L, responses.get(0).getChurchId());
        assertEquals("Chapel", responses.get(0).getChurchName());
        assertEquals(10L, responses.get(1).getChurchId());
        assertEquals("Annex", responses.get(1).getChurchName());
    }

    @Test
    void list_returnsEmptyWhenUserHasNoScopes() {
        when(scopeRepository.findByUserId(4L)).thenReturn(List.of());

        assertTrue(controller.list(4L).isEmpty());
    }

    @Test
    void add_persistsScopeAndReturnsNoContent() {
        when(churchRepository.findById(9L)).thenReturn(java.util.Optional.of(church(9L, "Chapel")));
        when(scopeRepository.existsByUserIdAndChurchId(4L, 9L)).thenReturn(false);

        assertEquals(HttpStatus.NO_CONTENT, controller.add(4L, new AddChurchScopeRequest(9L)).getStatusCode());

        ArgumentCaptor<UserChurchScope> saved = ArgumentCaptor.forClass(UserChurchScope.class);
        verify(scopeRepository).save(saved.capture());
        assertEquals(4L, saved.getValue().getUserId());
        assertEquals(9L, saved.getValue().getChurch().getId());
    }

    @Test
    void add_returnsNoContentWithoutDuplicateRow() {
        when(churchRepository.findById(9L)).thenReturn(java.util.Optional.of(church(9L, "Chapel")));
        when(scopeRepository.existsByUserIdAndChurchId(4L, 9L)).thenReturn(true);

        assertEquals(HttpStatus.NO_CONTENT, controller.add(4L, new AddChurchScopeRequest(9L)).getStatusCode());

        verify(scopeRepository, never()).save(any());
    }

    @Test
    void add_rejectsUnknownChurch() {
        when(churchRepository.findById(99L)).thenReturn(java.util.Optional.empty());

        assertThrows(ResourceNotFoundException.class,
                () -> controller.add(4L, new AddChurchScopeRequest(99L)));
        verify(scopeRepository, never()).save(any());
    }

    @Test
    void remove_deletesOnlyMatchingChurchScope() {
        UserChurchScope matching = scope(1L, 4L, church(9L, "Chapel"));
        UserChurchScope other = scope(2L, 4L, church(10L, "Annex"));
        when(scopeRepository.findByUserId(4L)).thenReturn(List.of(matching, other));

        assertEquals(HttpStatus.NO_CONTENT, controller.remove(4L, 9L).getStatusCode());

        verify(scopeRepository).delete(matching);
        verify(scopeRepository, never()).delete(other);
    }

    @Test
    void remove_keepsScopesWhenChurchAbsent() {
        when(scopeRepository.findByUserId(4L)).thenReturn(List.of(scope(1L, 4L, church(9L, "Chapel"))));

        assertEquals(HttpStatus.NO_CONTENT, controller.remove(4L, 77L).getStatusCode());

        verify(scopeRepository, never()).delete(any());
    }

    private Church church(Long id, String name) {
        return Church.builder().id(id).name(name).address("addr").build();
    }

    private UserChurchScope scope(Long id, Long userId, Church church) {
        UserChurchScope scope = UserChurchScope.builder().userId(userId).church(church).build();
        scope.setId(id);
        return scope;
    }
}
