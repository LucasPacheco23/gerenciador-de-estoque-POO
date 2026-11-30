-- Cria o banco de dados com suporte a caracteres Unicode.
CREATE DATABASE IF NOT EXISTS gerenciador_estoque
    CHARACTER SET utf8mb4
    COLLATE utf8mb4_unicode_ci;

-- Seleciona o banco em que a tabela será criada.
USE gerenciador_estoque;

-- Cria a tabela de produtos com código gerado automaticamente.
CREATE TABLE IF NOT EXISTS produtos (
    codigo INT AUTO_INCREMENT PRIMARY KEY,
    nome VARCHAR(150) NOT NULL,
    quantidade INT NOT NULL,
    -- Exige que o nome tenha conteúdo após remover espaços das extremidades.
    CONSTRAINT chk_produto_nome
        CHECK (CHAR_LENGTH(TRIM(nome)) > 0),
    -- Permite estoque zerado e impede quantidades negativas.
    CONSTRAINT chk_produto_quantidade
        CHECK (quantidade >= 0)
) ENGINE = InnoDB;
