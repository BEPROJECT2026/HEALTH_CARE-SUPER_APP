import React, { useEffect, useRef, useState } from 'react';
import { Link } from 'react-router-dom';
import { Bot, Send, Siren, HeartHandshake, Info, User as UserIcon } from 'lucide-react';
import { Card } from '../../components/common/Card';
import { Button } from '../../components/common/Button';
import { Badge } from '../../components/common/Badge';
import { useAuth } from '../../auth/AuthContext';
import {
  assistantReply, ASSISTANT_DISCLAIMER, SUGGESTED_PROMPTS, type AssistantReply,
} from '../../lib/assistantRules';

interface ChatMessage {
  id: number;
  from: 'user' | 'assistant';
  text: string;
  reply?: AssistantReply;
}

export const AssistantPage: React.FC = () => {
  const { user } = useAuth();
  const firstName = user?.fullName?.split(' ')[0];
  const [input, setInput] = useState('');
  const [messages, setMessages] = useState<ChatMessage[]>(() => [{
    id: 0, from: 'assistant',
    text: `Hello${firstName ? ' ' + firstName : ''}! I can suggest which kind of doctor to see and help you find your way around HealthConnect. How can I help today?`,
  }]);
  const nextId = useRef(1);
  const endRef = useRef<HTMLDivElement>(null);

  useEffect(() => { endRef.current?.scrollIntoView({ block: 'end' }); }, [messages]);

  const send = (raw: string) => {
    const message = raw.trim().slice(0, 500);
    if (!message) return;
    const reply = assistantReply(message);
    setMessages(current => [
      ...current,
      { id: nextId.current++, from: 'user', text: message },
      { id: nextId.current++, from: 'assistant', text: reply.text, reply },
    ]);
    setInput('');
  };

  return (
    <div className="max-w-4xl mx-auto space-y-5">
      <div className="flex flex-wrap items-end justify-between gap-3">
        <div>
          <div className="flex items-center gap-2">
            <Badge variant="teal">Rule-based assistant</Badge>
            <Badge variant="slate">Messages are not saved</Badge>
          </div>
          <h1 className="text-2xl font-black mt-2 flex items-center gap-2">
            <Bot className="text-teal-600" />HealthConnect Assistant
          </h1>
          <p className="text-sm text-slate-500 dark:text-slate-400 mt-1">
            Symptom guidance and help using the app, with emergency signs checked first.
          </p>
        </div>
      </div>

      <div role="note" className="flex gap-2 rounded-xl border border-amber-200 bg-amber-50 p-3 text-sm text-amber-800 dark:border-amber-900/50 dark:bg-amber-900/20 dark:text-amber-300">
        <Info className="w-4 h-4 mt-0.5 shrink-0" />{ASSISTANT_DISCLAIMER}
      </div>

      <Card padding="none" className="flex flex-col h-[560px]">
        <div className="flex-1 overflow-y-auto p-5 space-y-4" aria-live="polite">
          {messages.map(message => message.from === 'user' ? (
            <div key={message.id} className="flex justify-end gap-2">
              <div className="max-w-[80%] rounded-2xl rounded-br-sm bg-teal-600 px-4 py-2.5 text-sm text-white">{message.text}</div>
              <div className="w-8 h-8 rounded-full bg-slate-200 dark:bg-slate-700 flex items-center justify-center shrink-0"><UserIcon className="w-4 h-4" /></div>
            </div>
          ) : (
            <div key={message.id} className="flex gap-2">
              <div className="w-8 h-8 rounded-full bg-teal-50 dark:bg-teal-900/40 text-teal-700 dark:text-teal-400 flex items-center justify-center shrink-0"><Bot className="w-4 h-4" /></div>
              <div className={`max-w-[80%] rounded-2xl rounded-bl-sm px-4 py-2.5 text-sm border ${
                message.reply?.urgency === 'EMERGENCY' ? 'bg-rose-50 border-rose-200 text-rose-900 dark:bg-rose-950/40 dark:border-rose-900 dark:text-rose-200'
                  : message.reply?.urgency === 'CRISIS' ? 'bg-indigo-50 border-indigo-200 text-indigo-900 dark:bg-indigo-950/40 dark:border-indigo-900 dark:text-indigo-200'
                  : 'bg-slate-50 border-slate-200 dark:bg-slate-800/60 dark:border-slate-700'}`}>
                {message.reply?.urgency === 'EMERGENCY' && <p className="font-bold flex items-center gap-1 mb-1"><Siren className="w-4 h-4" />Possible emergency</p>}
                {message.reply?.urgency === 'CRISIS' && <p className="font-bold flex items-center gap-1 mb-1"><HeartHandshake className="w-4 h-4" />Support is available now</p>}
                <p>{message.text}</p>
                {!!message.reply?.actions.length && (
                  <div className="flex flex-wrap gap-2 mt-3">
                    {message.reply.actions.map(action => (
                      <Link key={action.path} to={action.path}
                        className="rounded-lg border border-teal-300 bg-white px-3 py-1.5 text-xs font-semibold text-teal-700 hover:bg-teal-50 dark:border-teal-800 dark:bg-slate-900 dark:text-teal-400">
                        {action.label}
                      </Link>
                    ))}
                  </div>
                )}
              </div>
            </div>
          ))}
          <div ref={endRef} />
        </div>

        <div className="border-t border-slate-200 dark:border-slate-800 p-4 space-y-3">
          <div className="flex flex-wrap gap-2">
            {SUGGESTED_PROMPTS.map(prompt => (
              <button key={prompt} type="button" onClick={() => send(prompt)}
                className="rounded-full border border-slate-200 dark:border-slate-700 px-3 py-1 text-xs text-slate-600 dark:text-slate-300 hover:border-teal-400 hover:text-teal-700">
                {prompt}
              </button>
            ))}
          </div>
          <form className="flex gap-2" onSubmit={event => { event.preventDefault(); send(input); }}>
            <label htmlFor="assistant-input" className="sr-only">Message</label>
            <input id="assistant-input" value={input} maxLength={500} onChange={event => setInput(event.target.value)}
              placeholder="Describe how you feel or ask about the app..."
              className="flex-1 rounded-xl border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 px-4 py-2.5 text-sm focus:outline-none focus:ring-2 focus:ring-teal-500" />
            <Button type="submit" leftIcon={<Send className="w-4 h-4" />} disabled={!input.trim()}>Send</Button>
          </form>
        </div>
      </Card>
    </div>
  );
};
