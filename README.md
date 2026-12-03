# ConectaDoações

Projeto de Programação Orientada a Objetos do Bacharelado em Sistemas de Informação do IFAL. O ConectaDoações aproxima pessoas que precisam de materiais escolares de quem pode doá-los.

## Integrantes

- Lukas Gomes da Silva
- Allysson Matheus Paulo Ferreira
- Abel Lucas Cavalcante de Melo

## Como executar no Windows

Instale o JDK 17 ou superior. Deixe o executável [sqlite3](https://www.sqlite.org/download.html) disponível no PATH. O aplicativo compila com o JDK, sem dependências Java externas.

Na raiz do projeto, execute:

```powershell
.\iniciar.cmd
```

Abra [localhost:8080](http://localhost:8080/). A página inicial redireciona para `/entrar`. Use **Ctrl+C** no terminal para encerrar o servidor.

## Cadastro e acesso

Em **Crie sua conta**, escolha o perfil de doador ou beneficiário. Os asteriscos identificam os campos obrigatórios e os exemplos orientam o preenchimento. Selecione primeiro a UF para ver os municípios daquele estado. A lista do IBGE está incluída no projeto e funciona offline.

Cada novo cadastro exige um e-mail único. Para entrar, informe o e-mail e a senha. O sistema abre a área correspondente ao perfil cadastrado.

## Estoque e solicitações

- **Doador.** Em **Meu estoque de materiais**, escolha o material, informe a quantidade e clique em **Adicionar ao estoque**. Adições do mesmo material somam ao saldo daquele doador. Em **Solicitações dos beneficiários**, consulte o número do pedido, o material, a quantidade e o nome de quem solicitou.
- **Beneficiário.** Em **Materiais disponíveis**, consulte o material, a quantidade em estoque e o nome de quem está doando. Em **Solicitar materiais**, adicione os itens e suas quantidades. Clique em **Confirmar solicitação** para que os doadores vejam o pedido. Confirmar um pedido não reserva nem desconta unidades do estoque.

## Banco local

Na primeira execução, o servidor copia `banco/banco-inicial.sqlite` para `dados-locais/conecta-doacoes.sqlite`. A cada inicialização, aplica [o esquema do banco](banco/esquema.sql) e cria as tabelas ausentes, preservando as contas e os estoques da versão anterior. As contas, os saldos e as solicitações confirmadas permanecem no SQLite após reiniciar. O rascunho de uma solicitação fica na sessão do beneficiário.

## Camadas e padrões

- **View.** Apresenta os formulários em HTML, recebe os dados e controla a sessão local.
- **VO.** Transporta os campos de cadastro, acesso e estoque.
- **BO.** Valida os dados, protege a senha, confere as credenciais e valida os materiais e as quantidades. `Conta` acrescenta o tipo, o endereço e o hash da senha aos dados comuns de `Usuario`.
- **DAO.** Grava contas, saldos por doador e itens de pedidos confirmados. Consulta os materiais disponíveis e as solicitações com os nomes dos respectivos titulares.

**Strategy.** O BO usa a interface `ProtecaoSenha`. A implementação usa PBKDF2 com HMAC-SHA256 e um sal aleatório por conta, com as APIs do JDK.

**Adapter.** `AdaptadorSqlite` executa as instruções por meio do programa `sqlite3`. O DAO mapeia os dados e delega ao adaptador a comunicação com o processo.

## Testes

O comando `.\iniciar.cmd testar` requer os arquivos Java da pasta `test`, ausente nesta versão do projeto.

Para verificar o fluxo pela interface, abra duas sessões de navegador, uma para cada perfil. Adicione um material ao estoque do doador e atualize a área do beneficiário para conferir o nome e a quantidade. Em seguida, confirme um pedido na sessão do beneficiário e atualize a área do doador para conferir os itens e o solicitante.
