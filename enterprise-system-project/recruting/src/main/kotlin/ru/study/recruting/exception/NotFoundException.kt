package ru.study.recruting.exception

class NotFoundException(
    entityName: String,
) : RuntimeException("$entityName not found")
