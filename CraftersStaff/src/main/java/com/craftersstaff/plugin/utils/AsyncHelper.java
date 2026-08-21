package com.craftersstaff.plugin.utils;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.Supplier;
import java.util.logging.Level;

/**
 * Utilidad centralizada para ejecutar tareas asíncronas con manejo robusto de errores.
 * 
 * Implementa un wrapper sobre CompletableFuture que:
 * - Captura cualquier Throwable en el hilo worker y lo loguea limpiamente.
 * - Nunca deja que una excepción en un hilo asíncrono rompa o paralice el Main Thread.
 * - Proporciona un Custom UncaughtExceptionHandler para ForkJoinPool.commonPool().
 */
@Singleton
public class AsyncHelper {

    private final JavaPlugin plugin;

    @Inject
    public AsyncHelper(JavaPlugin plugin) {
        this.plugin = plugin;
        installGlobalUncaughtHandler();
    }

    /**
     * Instala un UncaughtExceptionHandler global en el ForkJoinPool que usa CompletableFuture.
     * Captura silenciosamente cualquier excepción no controlada en worker threads.
     */
    private void installGlobalUncaughtHandler() {
        Thread.setDefaultUncaughtExceptionHandler((thread, throwable) -> {
            // Ignorar interrupciones normales del scheduler de Bukkit
            if (throwable instanceof InterruptedException) {
                Thread.currentThread().interrupt();
                return;
            }
            plugin.getLogger().log(
                Level.SEVERE,
                "[CraftersStaff] Uncaught exception in thread [" + thread.getName() + "]",
                throwable
            );
        });
    }

    /**
     * Ejecuta una tarea de tipo Runnable en el pool asíncrono.
     * Garantiza que cualquier excepción sea capturada y logueada.
     *
     * @param taskName Nombre descriptivo para el log de errores
     * @param task La tarea a ejecutar
     * @return CompletableFuture<Void> con manejo de errores integrado
     */
    public CompletableFuture<Void> runAsync(String taskName, Runnable task) {
        return CompletableFuture.runAsync(task)
            .exceptionally(throwable -> {
                Throwable cause = (throwable instanceof CompletionException) 
                    ? throwable.getCause() : throwable;
                plugin.getLogger().log(
                    Level.SEVERE,
                    "[CraftersStaff] Error en tarea asíncrona [" + taskName + "]",
                    cause
                );
                return null; // Termina limpiamente sin propagar
            });
    }

    /**
     * Ejecuta una tarea de tipo Supplier<T> en el pool asíncrono.
     * Ante cualquier error, loguea y devuelve el valor de fallback.
     *
     * @param taskName Nombre descriptivo para el log
     * @param task La tarea que retorna un valor
     * @param fallback Valor a retornar en caso de error
     * @return CompletableFuture<T> con manejo de errores integrado
     */
    public <T> CompletableFuture<T> supplyAsync(String taskName, Supplier<T> task, T fallback) {
        return CompletableFuture.supplyAsync(task)
            .exceptionally(throwable -> {
                Throwable cause = (throwable instanceof CompletionException)
                    ? throwable.getCause() : throwable;
                plugin.getLogger().log(
                    Level.SEVERE,
                    "[CraftersStaff] Error en tarea asíncrona [" + taskName + "]",
                    cause
                );
                return fallback;
            });
    }
}
