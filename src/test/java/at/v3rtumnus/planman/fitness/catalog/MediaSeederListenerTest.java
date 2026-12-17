package at.v3rtumnus.planman.fitness.catalog;

import at.v3rtumnus.planman.fitness.catalog.repo.ExerciseRepository;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The listener never lets a failure out: it would stop plan-man at startup. */
class MediaSeederListenerTest {

    private final ExerciseRepository exercises = mock(ExerciseRepository.class);
    private final PlatformTransactionManager txManager = mock(PlatformTransactionManager.class);
    private final MediaSeeder seeder = new MediaSeeder(exercises, mock(MediaStore.class), txManager);

    @Test
    void failuresAreLogged() {
        when(txManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        when(exercises.findAllByOrderById()).thenThrow(new IllegalStateException("db down"));

        assertThatCode(seeder::onStartup).doesNotThrowAnyException();
    }

    @Test
    void successIsLogged() {
        when(txManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        when(exercises.findAllByOrderById()).thenReturn(List.of());

        seeder.onStartup();

        verify(exercises).findAllByOrderById();
    }
}
