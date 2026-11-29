SELECT 1 / CASE WHEN current_schema() SIMILAR TO 'exam[_]test[_][0-9a-f]{32}' THEN 1 ELSE 0 END;
INSERT INTO test_groups(id,title,skill_type) VALUES
    (100,'Full reading','reading'),(200,'Incomplete reading','reading'),(300,'Legacy listening','listening');
INSERT INTO reading_passages(id,test_group_id,order_index,title,content)
SELECT 100+i,100,i,'Part '||i,'Passage text' FROM generate_series(1,3) i;
INSERT INTO reading_question_groups(id,passage_id,order_index,group_type,instruction,shared_content,image_url)
SELECT id,id,1,'SHORT_ANSWER','Answer briefly','Shared text','image.png' FROM reading_passages;
INSERT INTO reading_questions(id,passage_id,question_group_id,order_index,question_text,question_type,correct_answer)
SELECT 1000+n,101+(n-1)/14,101+(n-1)/14,n,'Question '||n,'SHORT_ANSWER','tree'
FROM generate_series(1,40) n;
INSERT INTO reading_answers(id,question_id,answer_key,normalized_answer,is_primary,explanation,quote_in_passage,paragraph_reference)
SELECT id,id,'tree','tree',true,'Explanation','Quotation','P1' FROM reading_questions;
INSERT INTO listening_tracks(id,test_group_id,order_index,title,audio_url,transcript)
VALUES (101,300,1,'Legacy','audio.mp3','Transcript');
INSERT INTO listening_questions(id,track_id,question_type,question_text,correct_answer)
VALUES (1001,101,'SHORT_ANSWER','Legacy question','Answer');
INSERT INTO users(id,email,user_name,password_hash,created_at) VALUES (901,'exam-test@example.invalid','Student','unused',now());
INSERT INTO submissions(id,user_id,reference_id,skill_type,answer_data,score,status,created_at)
VALUES (902,901,101,'reading','{"1001":"tree"}',1,'COMPLETED',now());
