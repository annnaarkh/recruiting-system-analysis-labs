# Сервис подбора персонала с записью на собеседования

Учебный проект по системному анализу. Работодатель публикует время собеседований по вакансии. Кандидат с одобренным откликом выбирает свободный слот.

## Лабораторные работы

| № | Задание | Материалы в репозитории |
| --- | --- | --- |
| **1** | Техническое задание | [Текст ТЗ](docs/specification.md) |
| 2 | Прототип интерфейса | [HTML-прототип работодателя и кандидата](docs/lab-02/index.html) |
| **3** | Физическая модель базы данных | [Физическая модель PostgreSQL (.drawio)](docs/lab-03/physical-model.drawio) · [PNG](docs/lab-03/physical-model.png) |
| 4 | Диаграммы BPMN и Sequence | [BPMN (.drawio)](docs/lab-04/bpmn.drawio) · [Отклик и запись](docs/lab-04/bpmn.png) · [Управление расписанием](docs/lab-04/bpmn-schedule.png) · [Отмена и история](docs/lab-04/bpmn-cancellation.png)<br>[Sequence (.drawio)](docs/lab-04/sequence.drawio) · [Конкурентное бронирование](docs/lab-04/sequence.png) · [Отмена и история](docs/lab-04/sequence-cancellation.png) |
| 6 | Реализация системы по ТЗ | [Реализация, запуск демонстрации и проверки](docs/lab-06/README.md), [OpenAPI](api-docs.json) |

Прототип открывается локально в браузере. Исходники `.drawio` открываются в diagrams.net. Отдельные листы доступны в PNG по ссылкам в таблице.

## Сборка и проверки

Приложение на Kotlin/Spring с PostgreSQL находится в модуле [recruting](enterprise-system-project/recruting/). Для компиляции приложения и тестов нужен JDK 17. Gradle Wrapper использует версию 8.13.

```sh
cd enterprise-system-project/recruting
./gradlew testClasses
```

Из корня репозитория демо запускается командой `bash docs/lab-06/demo.sh`. Требования к окружению и команды тестирования приведены в [лабораторной №6](docs/lab-06/README.md).
