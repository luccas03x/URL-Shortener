<h1 align="center">🔗 URL Shortener</h1>

<p align="center">
  Encurtador de URLs serverless na AWS: uma função cria o link curto com data de expiração e outra redireciona quem abre o link para a URL original. Feito em Java, com AWS Lambda, Amazon S3 e API Gateway.
</p>

<p align="center">
  <img alt="Arquitetura do projeto: o cliente chama o API Gateway, que aciona a Lambda de criação ou a de redirecionamento, e as duas usam o Amazon S3" src="./readme/banner.png" width="100%">
</p>

## 📌 Sobre

Fiz esse projeto acompanhando as três aulas do **Curso Gratuito de Java** (Java na Prática by AWS), da [Rocketseat](https://www.rocketseat.com.br/), com a Fernanda Kipper. O projeto não tem telas nem servidor: são duas funções **AWS Lambda** em Java, chamadas por um **API Gateway**, que guardam os links num bucket do **Amazon S3**. Cada link curto vira um arquivo `.json` no bucket com a URL original e a data em que ele expira.

| Aula | O que entra no projeto |
|---|---|
| 1 | Conta na AWS e o nível gratuito, o que são funções serverless, primeira função no console, projeto Maven no IntelliJ e a Lambda que lê o corpo da requisição e gera o código curto |
| 2 | Bucket no S3, a classe `UrlData`, gravação do link no bucket, `.jar` com o Maven Shade e permissão da Lambda para gravar no S3 |
| 3 | Lambda de redirecionamento (lê o link no S3, responde `302` ou `410`), logs no CloudWatch e API Gateway com as rotas `POST /create` e `GET /{urlCode}` |

| Pasta | O que tem |
|---|---|
| [`CreateUrlLambda/`](CreateUrlLambda) | Lambda que recebe a URL original e a expiração, gera o código e salva no S3 |
| [`RedirectUrlShortener/`](RedirectUrlShortener) | Lambda que recebe o código, busca no S3 e redireciona para a URL original |

## ✨ Funcionalidades

| Método | Rota | Lambda | O que faz |
|---|---|---|---|
| `POST` | `/create` | `CreateUrlLambda` | Recebe `originalUrl` e `expirationTime` e devolve o `code` do link curto |
| `GET` | `/{urlCode}` | `RedirectUrlShortener` | Redireciona (`302`) para a URL original, ou responde `410` se o link expirou |

- **Código curto de 8 caracteres**, tirado de um UUID
- **Expiração configurável**: o `expirationTime` é um timestamp Unix em segundos (como os do [Epoch Converter](https://www.epochconverter.com/), usado nas aulas)
- **Sem banco de dados**: cada link é um arquivo `código.json` no S3
- **Respostas de erro com status certo**: `400` para dados inválidos, `404` para código que não existe e `410` para link expirado

Exemplo de cadastro e resposta:

```json
{
  "originalUrl": "https://www.rocketseat.com.br",
  "expirationTime": "1893456000"
}
```

```json
{
  "code": "1d389a01"
}
```

Depois, abrir `https://SEU-ID.execute-api.us-east-1.amazonaws.com/1d389a01` no navegador leva para a URL original.

## ▶️ Como executar

O projeto roda na AWS, então precisa de uma conta (dá para usar o nível gratuito) e do **Java 17 ou mais novo** (JDK) com o **Maven** para gerar os `.jar`.

**1. Gerar os `.jar`**

```bash
cd CreateUrlLambda
mvn clean package

cd ../RedirectUrlShortener
mvn clean package
```

Cada pasta gera um `.jar` em `target/` (o que não começa com `original-`). No IntelliJ também dá para rodar `mvn clean package` pela aba do Maven, como nas aulas.

**2. Criar o bucket no S3**

Crie um bucket no S3. O nome de bucket é único no mundo todo, então o das aulas (`url-shortener-storage-lambda`) provavelmente já está em uso: escolha outro.

**3. Criar as duas Lambdas**

Crie duas funções com o runtime **Java 17**, envie o `.jar` de cada uma e configure:

| Lambda | Manipulador (handler) | Permissão no S3 |
|---|---|---|
| `CreateUrlLambda` | `com.rocketseat.createUrlShortner.Main::handleRequest` | `s3:PutObject` no bucket |
| `RedirectUrlShortener` | `com.rocketseat.redirectUrlShortener.Main::handleRequest` | `s3:GetObject` no bucket |

Nas duas, crie a variável de ambiente **`BUCKET_NAME`** com o nome do seu bucket (em **Configuração > Variáveis de ambiente**). A permissão é dada na função IAM de cada Lambda, em **Configuração > Permissões**.

**4. Criar o API Gateway**

Crie uma **API HTTP** no API Gateway com duas rotas:

- `POST /create` integrada à `CreateUrlLambda`
- `GET /{urlCode}` integrada à `RedirectUrlShortener`

A URL da API aparece em **Estágios** como "Invocar URL".

**5. Testar**

O arquivo [`requests.http`](requests.http) tem as duas requisições prontas para a extensão **REST Client** do VS Code: é só trocar o `baseUrl` pela URL da sua API. Também dá para usar o Insomnia, como nas aulas, ou o Postman.

## 🔧 O que eu mudei nesta revisão

Revisei o projeto antes de publicar com a ajuda do **Claude**. Ele me ajudou a revisar o código das duas Lambdas, encontrar e corrigir os bugs e fazer estas mudanças em relação ao código das aulas. As rotas, os campos e as respostas de sucesso continuam iguais.

**Criação do link (`CreateUrlLambda`)**

- **Qualquer erro nos dados derrubava a Lambda**, e o API Gateway respondia só `500 Internal Server Error`. Agora corpo vazio, JSON inválido, `originalUrl` faltando ou `expirationTime` que não é número voltam `400` com uma mensagem explicando o erro.
- **Mandar o `expirationTime` como número** (`1893456000` em vez de `"1893456000"`) quebrava a Lambda, porque o JSON era lido como se todos os valores fossem texto. Agora os dois jeitos funcionam.
- **Dava para salvar um link que nem é URL**, como `abc` ou `javascript:...`. Agora a `originalUrl` precisa começar com `http://` ou `https://`.
- **Dava para criar um link que já nasce expirado** (com uma data no passado). Agora isso volta `400`.
- **Quando o API Gateway manda o corpo em Base64** (o que depende do `Content-Type` da requisição), a Lambda tentava ler o texto codificado como JSON. Agora ela decodifica antes.

**Redirecionamento (`RedirectUrlShortener`)**

- **A `UrlData` não tinha o `@NoArgsConstructor`**, e o Jackson não conseguia montar o objeto lido do S3. Na Aula 3 o erro aparece no CloudWatch e é corrigido na hora; aqui ele já vem corrigido, e coloquei o construtor também na `UrlData` da outra Lambda.
- **Um código que não existe dava erro `500`**. Agora volta `404`.
- **Num estágio que não é o `$default`** (como o `producao` criado na aula), o caminho chega como `/producao/abc123`, e o código era montado apagando todas as barras, virando `producaoabc123`. Agora o código vem da própria rota `/{urlCode}`, e só o último pedaço do caminho é usado se ela não vier.
- **Chamar sem código** jogava uma exceção que virava `500`. Agora volta `400`.
- **O arquivo lido do S3 não era fechado** depois de usado. Agora ele é fechado sempre.

**Projeto**

- **O nome do bucket estava fixo no código** e só funcionava na conta da aula. Agora as duas Lambdas leem o nome da variável de ambiente `BUCKET_NAME` (e usam o da aula se ela não existir).
- **Atualizei o Jackson da versão 2.12.3 para a 2.17.2**, que corrige falhas de segurança conhecidas da versão antiga.
- **Tirei a dependência `aws-lambda-java-log4j2`**, que não era usada e só deixava o `.jar` maior.
- **Atualizei o Lombok e o configurei como annotation processor** no `pom.xml`, para o projeto compilar também nos JDK mais novos (até o 25), e atualizei o Maven Shade.
- **As mensagens de erro do S3 vão para o log da Lambda** no CloudWatch, em vez de aparecerem para quem chamou a API.
- **Adicionei o `requests.http`** com as requisições de exemplo.

## 🛠️ Tecnologias

- Java 17
- [AWS Lambda](https://aws.amazon.com/pt/lambda/) (funções serverless)
- [Amazon S3](https://aws.amazon.com/pt/s3/) (armazenamento dos links)
- [Amazon API Gateway](https://aws.amazon.com/pt/api-gateway/) (rotas HTTP)
- [AWS SDK for Java 2.x](https://aws.amazon.com/pt/sdk-for-java/)
- [Jackson](https://github.com/FasterXML/jackson) (leitura e escrita de JSON)
- [Lombok](https://projectlombok.org/)
- Maven (com o Maven Shade para gerar o `.jar`)
- IntelliJ IDEA, Insomnia e CloudWatch (desenvolvimento e testes)

## 🧠 O que eu aprendi

- O que é **computação serverless** e como funciona o nível gratuito da AWS
- Criar uma função **Lambda** pelo console e testar com eventos de exemplo
- Escrever uma Lambda em Java implementando o `RequestHandler` e o método `handleRequest`
- Ler o corpo da requisição e montar a resposta com `Map`s
- Converter JSON em objeto e objeto em JSON com o `ObjectMapper` do **Jackson**
- Gerar identificadores com o `UUID`
- Empacotar o projeto num único `.jar` com as dependências usando o **Maven Shade** e enviar para a Lambda
- Criar um bucket no **S3** e gravar e ler arquivos com o `S3Client`, o `PutObjectRequest` e o `GetObjectRequest`
- Dar permissões para a Lambda com políticas do **IAM**
- Trabalhar com timestamps Unix em segundos para controlar a expiração
- Responder um redirecionamento com o status `302` e o cabeçalho `Location`, e um link expirado com o `410`
- Investigar erros nos logs do **CloudWatch**
- Criar uma API HTTP no **API Gateway**, com rotas, parâmetros no caminho (`/{urlCode}`), integrações com Lambda e estágios

## 🙏 Créditos

Esse é um projeto de estudo feito acompanhando as aulas do **Curso Gratuito de Java** (Java na Prática by AWS), da [**Rocketseat**](https://www.rocketseat.com.br/), com a Fernanda Kipper. A ideia e o código base são do material das aulas. A imagem do topo é um desenho da arquitetura do projeto, refeito a partir do diagrama mostrado nas aulas.
