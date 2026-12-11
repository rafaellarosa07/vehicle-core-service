package br.com.fiap.vehiclecore.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import java.time.Clock;
import java.time.Duration;
import java.time.ZoneId;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration
public class AppConfig {

    @Bean
    public Clock clock() {
        return Clock.system(ZoneId.of("America/Sao_Paulo"));
    }

    /** Cliente HTTP para o serviço de venda de veículos (comunicação síncrona via HTTP). */
    @Bean
    public RestClient salesRestClient(RestClient.Builder builder,
                                      @Value("${app.sales-service.url}") String baseUrl,
                                      @Value("${app.sales-service.internal-token:}") String internalToken,
                                      @Value("${app.sales-service.timeout:5s}") Duration timeout) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(timeout);
        requestFactory.setReadTimeout(timeout);
        return builder
                .baseUrl(baseUrl)
                .defaultHeader("X-Internal-Token", internalToken)
                .requestFactory(requestFactory)
                .build();
    }

    @Bean
    public OpenAPI openApi() {
        return new OpenAPI().info(new Info()
                .title("Vehicle Core Service")
                .version("1.0.0")
                .description("Serviço principal da plataforma de revenda de veículos: cadastro e edição de veículos "
                        + "e webhook para a entidade de pagamento. Integra-se via HTTP ao serviço de vendas."));
    }
}
