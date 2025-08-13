package org.petProj.shift; // Более "правдоподобное" имя пакета

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.PrintStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public class Main {

    public static void main(String[] args) {
        try {
            // Парсим аргументы командной строки
            AppConfig config = AppConfig.parse(args);
            if (config.showHelp) {
                AppConfig.printHelp(System.out);
                return;
            }

            DataProcessor processor = new DataProcessor(config);
            if (config.statOnly) {
                // Если нужен только отчет по статистике
                processor.createAndShowStats();
            } else {
                // Основной режим: обработка файлов и создание отчетов по департаментам
                processor.processDepartmentFiles();
            }
        } catch (AppConfig.ConfigException e) {
            System.err.println("Ошибка в параметрах запуска: " + e.getMessage());
            System.err.println("Используйте --help для получения справки.");
            System.exit(1);
        } catch (Exception e) {
            // Ловим все остальные непредвиденные ошибки
            System.err.println("Произошла критическая ошибка:");
            e.printStackTrace();
            System.exit(2);
        }
    }

    // Конфигурация приложения, получаемая из аргументов командной строки
    static class AppConfig {
        enum SortBy { NONE, NAME, SALARY }
        enum Order { ASC, DESC }
        enum StatOutput { CONSOLE, FILE }

        boolean showHelp = false;
        boolean statOnly = false;
        SortBy sortBy = SortBy.NONE;
        Order sortOrder = Order.ASC;
        StatOutput statOutput = StatOutput.CONSOLE;
        Path statFilePath = null;

        // Метод для разбора аргументов
        static AppConfig parse(String[] args) {
            AppConfig cfg = new AppConfig();
            for (String arg : args) {
                if ("--help".equals(arg)) {
                    cfg.showHelp = true;

                } else if ("--stat".equals(arg)) {
                    cfg.statOnly = true;

                } else if (arg.startsWith("--sort=") || arg.startsWith("-s=")) {
                    String value = arg.substring(arg.indexOf('=') + 1).trim().toLowerCase(Locale.ROOT);
                    switch (value) {
                        case "name"   -> cfg.sortBy = SortBy.NAME;
                        case "salary" -> cfg.sortBy = SortBy.SALARY;
                        default -> throw new ConfigException("недопустимое значение для --sort/-s: " + value);
                    }

                } else if (arg.startsWith("--order=")) {
                    String value = arg.substring("--order=".length()).trim().toLowerCase(Locale.ROOT);
                    switch (value) {
                        case "asc"  -> cfg.sortOrder = Order.ASC;
                        case "desc" -> cfg.sortOrder = Order.DESC;
                        default -> throw new ConfigException("недопустимое значение для --order: " + value);
                    }

                } else if (arg.startsWith("--output=") || arg.startsWith("-o=")) {
                    String value = arg.substring(arg.indexOf('=') + 1).trim().toLowerCase(Locale.ROOT);
                    switch (value) {
                        case "console" -> cfg.statOutput = StatOutput.CONSOLE;
                        case "file"    -> cfg.statOutput = StatOutput.FILE;
                        default -> throw new ConfigException("недопустимое значение для --output/-o: " + value);
                    }

                } else if (arg.startsWith("--path=")) {
                    String value = arg.substring("--path=".length()).trim();
                    cfg.statFilePath = Paths.get(value);

                } else {
                    throw new ConfigException("неизвестный параметр: " + arg);
                }
            }
            validateConfig(cfg);
            return cfg;
        }


        private static void validateConfig(AppConfig cfg) {
            if (cfg.statOnly) {
                // Разрешаем передавать --sort/--order вместе с --stat, но игнорируем их.
                if (cfg.statOutput == StatOutput.FILE && cfg.statFilePath == null) {
                    throw new ConfigException("для --output=file необходимо указать путь через --path=<файл>");
                }
                if (cfg.statOutput == StatOutput.CONSOLE && cfg.statFilePath != null) {
                    throw new ConfigException("флаг --path можно использовать только с --output=file");
                }
            } else {
                // В обычном режиме по-прежнему запрещаем --order без --sort
                if (cfg.sortBy == SortBy.NONE && cfg.sortOrder != Order.ASC) {
                    throw new ConfigException("флаг --order нельзя использовать без --sort");
                }
            }
        }


        static void printHelp(PrintStream out) {
            out.println("Использование программы:");
            out.println("  java -jar app.jar [--sort=name|salary --order=asc|desc]");
            out.println("  java -jar app.jar --stat [--output=console|file | -o=console|file] [--path=FILE]");
            out.println("  Сокращения: -s=name|salary, -o=console|file");
            out.println();
            out.println("Описание режимов:");
            out.println("  1. Основной режим: чтение *.sb из текущей папки, создание ./output/<Dept>.sb и ./output/error.log");
            out.println("  2. Режим статистики (--stat): выводит 'department, min, max, mid'.");
            out.println("     В режиме --stat параметры сортировки игнорируются.");
        }


        // Внутреннее исключение для ошибок конфигурации
        static class ConfigException extends RuntimeException {
            ConfigException(String msg) { super(msg); }
        }
    }

    // Классы для представления сущностей
    static class Manager {
        final int id;
        final String name;
        final String salaryRaw; // Зарплата в виде строки, как в файле
        final String department;

        Manager(int id, String name, String salaryRaw, String department) {
            this.id = id;
            this.name = name.trim();
            this.salaryRaw = salaryRaw.trim();
            this.department = department.trim();
        }

        BigDecimal getSalary() { return parseSalary(salaryRaw); }
    }

    static class Employee {
        final int id;
        final String name;
        final String salaryRaw;
        final int managerId;

        Employee(int id, String name, String salaryRaw, int managerId) {
            this.id = id;
            this.name = name.trim();
            this.salaryRaw = salaryRaw.trim();
            this.managerId = managerId;
        }

        BigDecimal getSalary() { return parseSalary(salaryRaw); }
    }

    // Основной класс, отвечающий за обработку данных
    static class DataProcessor {
        private final AppConfig config;
        private final Path currentDir = Paths.get("").toAbsolutePath();
        private final Path outputDir = currentDir.resolve("output");

        DataProcessor(AppConfig config) { this.config = config; }

        // Главный метод для обработки файлов по департаментам
        public void processDepartmentFiles() throws IOException {
            List<Path> sourceFiles = findInputFiles();
            if (sourceFiles.isEmpty()) {
                System.out.println("В директории " + currentDir + " не найдено файлов с расширением .sb");
                return;
            }

            Files.createDirectories(outputDir);
            Path errorLogPath = outputDir.resolve("error.log");

            // Используем два прохода по файлам.
            // 1. Первый проход: собираем всех менеджеров и проверяем их на уникальность в рамках департамента.
            // 2. Второй проход: собираем сотрудников и привязываем их к валидным менеджерам.

            try (BufferedWriter errorWriter = Files.newBufferedWriter(errorLogPath, StandardCharsets.UTF_8)) {

                // --- Первый проход: ищем и валидируем менеджеров ---
                Map<String, Manager> validManagersByDept = findAndValidateManagers(sourceFiles, errorWriter);
                Map<Integer, Manager> managersById = new HashMap<>();
                validManagersByDept.values().forEach(m -> managersById.put(m.id, m));

                // --- Второй проход: обрабатываем сотрудников ---
                Map<String, List<Employee>> employeesByDept = findAndGroupEmployees(sourceFiles, managersById, errorWriter);

                // --- Финальный этап: создание файлов для каждого департамента ---
                for (Map.Entry<String, Manager> entry : validManagersByDept.entrySet()) {
                    String departmentName = entry.getKey();
                    Manager manager = entry.getValue();
                    List<Employee> employees = employeesByDept.getOrDefault(departmentName, new ArrayList<>());

                    // Сортируем сотрудников, если нужно
                    if (config.sortBy != AppConfig.SortBy.NONE) {
                        sortEmployees(employees, config.sortBy, config.sortOrder);
                    }

                    // Записываем результат в файл
                    writeDepartmentFile(departmentName, manager, employees);
                }
            }
        }

        // Метод для сбора и вывода статистики
        public void createAndShowStats() throws IOException {
            List<Path> sourceFiles = findInputFiles();
            if (sourceFiles.isEmpty()) {
                System.out.println("В директории " + currentDir + " не найдено файлов с расширением .sb");
                return;
            }

            // Нам нужны только валидные менеджеры, чтобы знать, какие департаменты существуют
            Map<String, Manager> validManagersByDept = findAndValidateManagers(sourceFiles, null);
            Map<Integer, Manager> managersById = new HashMap<>();
            validManagersByDept.values().forEach(m -> managersById.put(m.id, m));

            // Собираем зарплаты сотрудников по департаментам
            Map<String, List<BigDecimal>> salariesByDept = new HashMap<>();
            for (Path file : sourceFiles) {
                for (String line : readAllLines(file)) {
                    ParsedLine data = parseLine(line);
                    if (data.kind == Kind.EMPLOYEE) {
                        Integer managerId = tryParseInt(data.departmentOrManagerId);
                        BigDecimal salary = parseSalary(data.salary);

                        // Пропускаем невалидные строки
                        if (salary == null || managerId == null) continue;

                        Manager manager = managersById.get(managerId);
                        // Убедимся, что сотрудник относится к валидному менеджеру/департаменту
                        if (manager != null) {
                            salariesByDept.computeIfAbsent(manager.department, k -> new ArrayList<>()).add(salary);
                        }
                    }
                }
            }

            // Формируем строки для вывода
            List<String> resultLines = new ArrayList<>();
            resultLines.add("department, min, max, mid"); // Заголовок CSV

            List<String> departmentNames = new ArrayList<>(validManagersByDept.keySet());
            departmentNames.sort(String.CASE_INSENSITIVE_ORDER);

            for (String deptName : departmentNames) {
                List<BigDecimal> salaries = salariesByDept.getOrDefault(deptName, List.of());

                BigDecimal min = BigDecimal.ZERO, max = BigDecimal.ZERO, avg = BigDecimal.ZERO;

                if (!salaries.isEmpty()) {
                    min = salaries.get(0);
                    max = salaries.get(0);
                    BigDecimal sum = BigDecimal.ZERO;
                    for (BigDecimal s : salaries) {
                        sum = sum.add(s);
                        if (s.compareTo(min) < 0) min = s;
                        if (s.compareTo(max) > 0) max = s;
                    }
                    // среднее считаем с запасной точностью, затем округляем
                    avg = sum.divide(new BigDecimal(salaries.size()), 10, RoundingMode.HALF_UP);
                }

                resultLines.add(String.format("%s, %s, %s, %s",
                        deptName, formatDecimal(min), formatDecimal(max), formatDecimal(avg)));
            }

            // Выводим результат в консоль или файл
            if (config.statOutput == AppConfig.StatOutput.CONSOLE) {
                resultLines.forEach(System.out::println);
            } else {
                // Убедимся, что родительская директория для файла существует
                Path parentDir = config.statFilePath.getParent();
                if (parentDir != null) {
                    Files.createDirectories(parentDir);
                }
                Files.write(config.statFilePath, resultLines, StandardCharsets.UTF_8);
            }
        }

        private Map<String, Manager> findAndValidateManagers(List<Path> sourceFiles, BufferedWriter errorWriter) throws IOException {
            // Временное хранилище, чтобы найти дубликаты
            Map<String, List<Manager>> potentialManagers = new LinkedHashMap<>();
            // Пройдемся по всем файлам и соберем всех, кто похож на менеджера
            for (Path file : sourceFiles) {
                for (String line : readAllLines(file)) {
                    ParsedLine data = parseLine(line);
                    if (data.kind == Kind.MANAGER) {
                        Manager m = data.toManager();
                        if (m == null) {
                            if (errorWriter != null) { errorWriter.write(data.rawLine); errorWriter.newLine(); }
                            continue;
                        }

                        // Менеджер валиден, только если у него есть все поля
                        if (m.getSalary() != null && !m.department.isEmpty() && !m.name.isEmpty()) {
                            potentialManagers.computeIfAbsent(m.department, k -> new ArrayList<>()).add(m);
                        } else if (errorWriter != null) {
                            errorWriter.write(data.rawLine); errorWriter.newLine();
                        }
                    } else if (data.kind == Kind.UNKNOWN && errorWriter != null) {
                        // Если строка вообще не распознана, тоже в лог ошибок
                        errorWriter.write(data.rawLine); errorWriter.newLine();
                    }
                }
            }

            Map<String, Manager> validManagers = new LinkedHashMap<>();
            Set<Integer> managerIds = new HashSet<>();
            Set<String> deptsWithProblems = new HashSet<>();

            // Теперь проверяем уникальность. У департамента должен быть ровно один менеджер.
            // И ID менеджера должен быть уникален во всей системе.
            for (Map.Entry<String, List<Manager>> entry : potentialManagers.entrySet()) {
                String dept = entry.getKey();
                List<Manager> managersInDept = entry.getValue();

                if (managersInDept.size() == 1) {
                    Manager m = managersInDept.get(0);
                    // Проверяем, не встречался ли нам уже менеджер с таким ID
                    if (!managerIds.contains(m.id)) {
                        validManagers.put(dept, m);
                        managerIds.add(m.id);
                    } else {
                        deptsWithProblems.add(dept);
                    }
                } else {
                    // Если менеджеров в отделе > 1 или 0 (хотя 0 тут не будет), отдел невалиден
                    deptsWithProblems.add(dept);
                }
            }

            // Если нашли проблемные департаменты, нужно записать ВСЕ строки с этими департаментами в лог
            if (!deptsWithProblems.isEmpty() && errorWriter != null) {
                for (Path file : sourceFiles) {
                    for (String line : readAllLines(file)) {
                        ParsedLine data = parseLine(line);
                        if (data.kind == Kind.MANAGER && deptsWithProblems.contains(data.departmentOrManagerId.trim())) {
                            errorWriter.write(line); errorWriter.newLine();
                        }
                    }
                }
                // Удаляем невалидные департаменты из финального списка
                deptsWithProblems.forEach(validManagers::remove);
            }

            return validManagers;
        }

        private Map<String, List<Employee>> findAndGroupEmployees(List<Path> sourceFiles, Map<Integer, Manager> managersById, BufferedWriter errorWriter) throws IOException {
            Map<String, List<Employee>> employeesByDept = new LinkedHashMap<>();
            for (Path file : sourceFiles) {
                for (String line : readAllLines(file)) {
                    ParsedLine data = parseLine(line);
                    if (data.kind == Kind.EMPLOYEE) {
                        Employee e = data.toEmployee();
                        Manager manager = (e != null) ? managersById.get(e.managerId) : null;

                        // Сотрудник валиден, если у него есть все поля и его менеджер существует
                        if (e != null && e.getSalary() != null && !e.name.isEmpty() && manager != null) {
                            employeesByDept.computeIfAbsent(manager.department, k -> new ArrayList<>()).add(e);
                        } else if (errorWriter != null) {
                            errorWriter.write(data.rawLine); errorWriter.newLine();
                        }
                    }
                }
            }
            return employeesByDept;
        }

        private void sortEmployees(List<Employee> employees, AppConfig.SortBy sortBy, AppConfig.Order order) {
            Comparator<Employee> comparator;
            if (sortBy == AppConfig.SortBy.NAME) {
                comparator = Comparator.comparing(emp -> emp.name.toLowerCase(Locale.ROOT));
            } else { // SALARY
                comparator = Comparator.comparing(Employee::getSalary);
            }

            if (order == AppConfig.Order.DESC) {
                comparator = comparator.reversed();
            }

            employees.sort(comparator);
        }

        private void writeDepartmentFile(String departmentName, Manager m, List<Employee> employees) throws IOException {
            // Защита от некорректных символов в имени файла
            String safeFileName = sanitizeFileName(departmentName) + ".sb";
            Path filePath = outputDir.resolve(safeFileName);

            try (BufferedWriter writer = Files.newBufferedWriter(filePath, StandardCharsets.UTF_8)) {
                // Сначала пишем менеджера (у него в выводе 4 поля)
                writer.write(String.join(",", "Manager", String.valueOf(m.id), m.name, m.salaryRaw));
                writer.newLine();

                // Затем всех сотрудников
                for (Employee emp : employees) {
                    writer.write(String.join(",", "Employee", String.valueOf(emp.id), emp.name, emp.salaryRaw, String.valueOf(emp.managerId)));
                    writer.newLine();
                }
            }
        }

        private List<Path> findInputFiles() throws IOException {
            List<Path> files = new ArrayList<>();
            // Ищем файлы только в текущей директории, не заходя в подпапки
            try (DirectoryStream<Path> stream = Files.newDirectoryStream(currentDir, "*.sb")) {
                for (Path path : stream) {
                    // Пропускаем файлы в папке output, чтобы не читать то, что сами же создали
                    if (Files.isRegularFile(path) && !path.getParent().getFileName().toString().equalsIgnoreCase("output")) {
                        files.add(path);
                    }
                }
            }
            // Сортируем для детерминированного (предсказуемого) порядка обработки
            files.sort(Comparator.comparing(
                    p -> p.getFileName().toString(),
                    String.CASE_INSENSITIVE_ORDER
            ));
            return files;
        }
    }

    // Доп утилиты для парсинга и форматирования
    enum Kind { MANAGER, EMPLOYEE, UNKNOWN }

    // Класс для хранения результата парсинга одной строки CSV
    static class ParsedLine {
        final Kind kind;
        final String rawLine; // Исходная строка для лога ошибок
        final String role;
        final String id;
        final String name;
        final String salary;
        final String departmentOrManagerId; // Департамент для менеджера или ID менеджера для сотрудника

        ParsedLine(Kind kind, String raw, String[] parts) {
            this.kind = kind;
            this.rawLine = raw;
            this.role = parts[0];
            this.id = parts[1];
            this.name = parts[2];
            this.salary = parts[3];
            this.departmentOrManagerId = parts.length > 4 ? parts[4] : null;
        }

        //Возвращаем null, если ID не парсится.
        Manager toManager() {
            Integer parsedId = tryParseInt(id);
            if (parsedId == null || departmentOrManagerId == null) return null;
            return new Manager(parsedId, name, salary, departmentOrManagerId);
        }

        // Фабричный метод для создания Employee. Возвращает null, если ID не парсятся.
        Employee toEmployee() {
            Integer parsedId = tryParseInt(id);
            Integer managerId = tryParseInt(departmentOrManagerId);
            if (parsedId == null || managerId == null) return null;
            return new Employee(parsedId, name, salary, managerId);
        }
    }

    // Парсит одну строку из файла
    private static ParsedLine parseLine(String line) {
        String[] parts = line.split(",", -1); // сохраняем пустые хвосты
        if (parts.length < 4 || parts.length > 5) {
            return new ParsedLine(Kind.UNKNOWN, line, new String[]{"","","","",""});
        }

        String[] safeParts = new String[5];
        System.arraycopy(parts, 0, safeParts, 0, parts.length);

        String role = safeParts[0].trim();
        Kind kind;
        if ("Manager".equals(role)) {
            // ВХОД: 5 полей (последнее — department)
            kind = (parts.length == 5) ? Kind.MANAGER : Kind.UNKNOWN;
        } else if ("Employee".equals(role)) {
            // ВХОД: 5 полей (последнее — managerId)
            kind = (parts.length == 5) ? Kind.EMPLOYEE : Kind.UNKNOWN;
        } else {
            kind = Kind.UNKNOWN;
        }
        return new ParsedLine(kind, line, safeParts);
    }

    // Безопасная попытка преобразовать строку в число
    private static Integer tryParseInt(String s) {
        if (s == null || s.trim().isEmpty()) return null;
        try {
            return Integer.valueOf(s.trim());
        } catch (NumberFormatException e) {
            return null; // Возвращаем null, если не получилось
        }
    }

    // Парсинг зарплаты. Должна быть положительным числом.
    private static BigDecimal parseSalary(String s) {
        if (s == null || s.trim().isEmpty()) return null;
        try {
            BigDecimal val = new BigDecimal(s.trim());
            // Зарплата не может быть отрицательной или нулевой
            return (val.compareTo(BigDecimal.ZERO) > 0) ? val : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    // Заменяет недопустимые в именах файлов символы на подчеркивание
    private static String sanitizeFileName(String name) {
        // Эти символы запрещены в именах файлов Windows
        return name.trim().replaceAll("[\\\\/:*?\"<>|]", "_");
    }

    // Округляет число ВВЕРХ до 2 знаков после запятой
    private static BigDecimal up2(BigDecimal v) {
        return v.setScale(2, RoundingMode.UP);
    }

    // Форматирует число для вывода статистики
    private static String formatDecimal(BigDecimal v) {
        // Сначала округляем по ТЗ, потом преобразуем в строку без научной нотации
        return up2(v).toPlainString();
    }

    // Читает все непустые строки из файла
    private static List<String> readAllLines(Path path) throws IOException {
        List<String> lines = new ArrayList<>();
        try (BufferedReader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (!line.trim().isEmpty()) {
                    lines.add(line);
                }
            }
        }
        return lines;
    }
}