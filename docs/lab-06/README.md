# Лабораторная №6. Запись на собеседование

[Код приложения](../../enterprise-system-project/recruting/) · [ТЗ](../specification.md) · [OpenAPI](../../api-docs.json)

## Демо

Для демо нужны JDK 17, Python 3, `curl` и утилиты PostgreSQL `initdb`, `pg_ctl` и `createdb`. Скрипт ищет утилиты через `pg_config --bindir`. В `PG_BINDIR` можно указать абсолютный путь к другому каталогу.

Из корня репозитория

```sh
bash docs/lab-06/demo.sh
```

Из каталога `enterprise-system-project/recruting`

```sh
bash ../../docs/lab-06/demo.sh
```

Скрипт запускает приложение с временной базой и проверяет сценарий от регистрации до отмены собеседования. При ошибке он покажет, где лежат логи.

## Тесты

```sh
cd enterprise-system-project/recruting
./gradlew test --tests 'ru.study.recruting.service.*'
```

Все тесты запускаются из каталога модуля. Для полного прогона нужны две пустые базы на `127.0.0.1` с именами, которые начинаются с `recruiting_lab06_`. В примере PostgreSQL работает на порту `55439`, а пользователь `lab_runner` может создавать базы.

```sh
createdb -h 127.0.0.1 -p 55439 -U lab_runner recruiting_lab06_clean
createdb -h 127.0.0.1 -p 55439 -U lab_runner recruiting_lab06_legacy
export RECRUITING_TEST_POSTGRES_URL=jdbc:postgresql://127.0.0.1:55439/recruiting_lab06_clean
export RECRUITING_TEST_LEGACY_POSTGRES_URL=jdbc:postgresql://127.0.0.1:55439/recruiting_lab06_legacy
export RECRUITING_TEST_POSTGRES_USER=lab_runner
./gradlew test --rerun-tasks
```

Если PostgreSQL требует пароль, тесты берут его из `RECRUITING_TEST_POSTGRES_PASSWORD`. При повторном прогоне оба URL должны указывать на новые пустые базы.
