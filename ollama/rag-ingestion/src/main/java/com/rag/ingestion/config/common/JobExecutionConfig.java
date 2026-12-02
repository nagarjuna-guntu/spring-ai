package com.rag.ingestion.config.common;

import org.springframework.batch.core.configuration.JobRegistry;
import org.springframework.batch.core.launch.support.JobOperatorFactoryBean;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.task.SimpleAsyncTaskExecutor;
import org.springframework.core.task.support.ContextPropagatingTaskDecorator;
import org.springframework.transaction.PlatformTransactionManager;

@Configuration
public class JobExecutionConfig {

    @Bean
    SimpleAsyncTaskExecutor batchJobTaskExecutor() {
        SimpleAsyncTaskExecutor executor = new SimpleAsyncTaskExecutor("ingestion-job-");

        executor.setVirtualThreads(true);
        executor.setConcurrencyLimit(1);
        executor.setTaskDecorator(new ContextPropagatingTaskDecorator());
        return executor;
    }

    @Bean
    JobOperatorFactoryBean jobOperatorFactoryBean(
            JobRepository jobRepository,
            JobRegistry jobRegistry,
            PlatformTransactionManager transactionManager,
            SimpleAsyncTaskExecutor batchJobTaskExecutor) {
        JobOperatorFactoryBean factoryBean = new JobOperatorFactoryBean();
        factoryBean.setJobRepository(jobRepository);
        factoryBean.setJobRegistry(jobRegistry);
        factoryBean.setTransactionManager(transactionManager);
        factoryBean.setTaskExecutor(batchJobTaskExecutor);
        return factoryBean;
    }
}
