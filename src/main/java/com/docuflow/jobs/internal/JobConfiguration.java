package com.docuflow.jobs.internal;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

@Configuration
class JobConfiguration {

    /** Dedicated pool so heavy OCR/extraction work never runs on HTTP request threads. */
    @Bean
    ThreadPoolTaskExecutor jobExecutor(JobProperties props) {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(props.workerThreads());
        executor.setMaxPoolSize(props.workerThreads());
        executor.setQueueCapacity(props.workerThreads());
        executor.setThreadNamePrefix("docuflow-job-");
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(30);
        executor.initialize();
        return executor;
    }
}
