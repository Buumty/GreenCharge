# GreenCharge

GreenCharge to aplikacja wspierająca obsługę ładowania pojazdów elektrycznych, tworzona w ramach zadania rekrutacyjnego do Codibly IT Academy.

## Lokalna baza danych

Ustaw `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME` i `SPRING_DATASOURCE_PASSWORD` w środowisku procesu lub w ignorowanym przez Git pliku `.env.local` w katalogu głównym repozytorium. Spring Boot importuje ten plik w formacie Java Properties, po jednej parze `klucz=wartość` w wierszu, bez cudzysłowów wokół wartości. Zmienne środowiskowe mają pierwszeństwo przed plikiem.

W `SPRING_DATASOURCE_URL` podaj adres `jdbc:postgresql://…` z parametrami TLS wymaganymi przez Neon. Nazwę użytkownika i hasło podaj osobno w pozostałych dwóch ustawieniach.

Uruchom backend z katalogu `backend` przy użyciu JDK 21 i polecenia `.\mvnw.cmd spring-boot:run`.
