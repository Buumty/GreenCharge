# GreenCharge

GreenCharge to aplikacja wspierająca obsługę ładowania pojazdów elektrycznych, tworzona w ramach zadania rekrutacyjnego do Codibly IT Academy.

## Lokalna baza danych

Ustaw `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME` i `SPRING_DATASOURCE_PASSWORD` w środowisku procesu lub w ignorowanym przez Git pliku `.env.local` w katalogu głównym repozytorium. Spring Boot importuje ten plik w formacie Java Properties, po jednej parze `klucz=wartość` w wierszu, bez cudzysłowów wokół wartości. Zmienne środowiskowe mają pierwszeństwo przed plikiem.

W `SPRING_DATASOURCE_URL` podaj adres `jdbc:postgresql://…` z parametrami TLS wymaganymi przez Neon. Nazwę użytkownika i hasło podaj osobno w pozostałych dwóch ustawieniach.

Uruchom backend z katalogu `backend` przy użyciu JDK 21 i polecenia `.\mvnw.cmd spring-boot:run`.

## Backend na Render

Utwórz **Web Service** z repozytorium i wybierz **Docker** jako środowisko uruchomieniowe oraz **Free** jako typ instancji. Ustaw **Root Directory** na `backend`, **Dockerfile Path** na `./Dockerfile` i **Docker Build Context Directory** na `.`. Pozostaw **Docker Command** puste, aby Render użył polecenia z obrazu. Jako **Health Check Path** możesz ustawić `/api/chargers`.

| Zmienna | Przeznaczenie |
|---|---|
| `SPRING_DATASOURCE_URL` | Adres JDBC PostgreSQL dla aplikacji, z TLS wymaganym przez Neon. Może korzystać z puli połączeń. |
| `SPRING_DATASOURCE_USERNAME` | Użytkownik bazy danych aplikacji. |
| `SPRING_DATASOURCE_PASSWORD` | Hasło użytkownika aplikacji. |
| `SPRING_FLYWAY_URL` | Bezpośredni adres JDBC do tej samej bazy i schematu w Neon. |
| `SPRING_FLYWAY_USER` | Użytkownik z uprawnieniami do wykonania migracji. |
| `SPRING_FLYWAY_PASSWORD` | Hasło użytkownika Flyway. |
| `GREENCHARGE_COOKIE_SECURE` | Ustawienie atrybutu Secure dla ciasteczka. Włącz go przy wdrożeniu przez HTTPS. |
| `PORT` | Port przekazywany przez Render. Jeśli zmienna jest nieustawiona, Spring Boot używa portu 8080. |

Dane dostępowe ustaw w **Environment** usługi. Flyway uruchamia się przy starcie i odczytuje własne ustawienia połączenia, jeśli zostały podane. Obraz ogranicza stertę JVM do 50% pamięci kontenera, aby zostawić miejsce na pamięć poza stertą przy limicie 512 MB.
