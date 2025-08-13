# Инструкция по запуску

## 1. Окружение
- **Java**: версия 17 .
- **Система сборки**: Maven 3.9.9.
- **Сторонние библиотеки**: нет.

## 2. Сборка
Выполнить в корне проекта:
```bash
mvn -q -DskipTests clean package
```
В результате в папке `target` появится файл:
```
app.jar
```

## 3. Входные данные
- Все входные `.sb` файлы должны находиться в директории запуска программы.
- Папка `output` создаётся автоматически, в неё программа записывает результаты работы и `error.log`.

## 4. Запуск

### Основной режим
```bash
java -jar target/app.jar
```
Создаёт для каждого департамента файл `<Department>.sb` и общий `error.log` с ошибочными строками.

### Сортировка сотрудников
```bash
java -jar target/app.jar --sort=name --order=asc
java -jar target/app.jar --sort=salary --order=desc
java -jar target/app.jar -s=salary --order=asc
```
Сортируются только сотрудники (менеджер всегда первый).

### Режим статистики
```bash
# В консоль
java -jar target/app.jar --stat

# В файл
java -jar target/app.jar --stat --output=file --path=output/stat.csv
java -jar target/app.jar --stat -o=file --path=output/statistics.txt
```
Выводит данные по департаментам: `department, min, max, mid`.

## 5. Особенности реализации
- Валидация данных: зарплата > 0, `managerId` должен существовать, в департаменте не более одного менеджера(иначе все в error).
- `error.log` содержит строки в оригинальном виде.
- Тримминг пробелов выполняется в выходных `.sb` файлах.
- `min`, `max`, `mid` в статистике округляются вверх (`RoundingMode.UP`) до 2 знаков.
- Департаменты в статистике выводятся в алфавитном порядке.
