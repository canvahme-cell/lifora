package com.lifora.core.common

import javax.inject.Qualifier

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class IoDispatcher

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class DefaultDispatcher

/** Application-wide coroutine scope that outlives screens (for writes that must finish). */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ApplicationScope
